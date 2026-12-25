package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.example.JarvisApplication
import com.example.archive.*
import kotlinx.coroutines.*
import java.util.Date

@Composable
internal fun ArchiveWelcome() {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val prefs=Imports.prefs(app)
    var show by remember { mutableStateOf(!prefs.getBoolean("shown",false)) }
    var ai by remember { mutableStateOf(false) }
    fun dismiss(){prefs.edit().putBoolean("shown",true).apply();show=false}
    val permissions=rememberLauncherForActivityResult(RequestMultiplePermissions()) { grants ->
        if(grants[Manifest.permission.READ_SMS]==true) {
            app.getSharedPreferences("voice",0).edit().putBoolean("searchSms",ai).apply()
            Imports.start(app)
            com.example.service.JarvisBackgroundService.start(app)
        } else Imports.progress.value="مجوز خواندن پیامک داده نشد"
        dismiss()
    }
    if(show) AlertDialog(onDismissRequest={dismiss()},title={Text("آرشیو شخصی پیامک‌ها",fontWeight=FontWeight.ExtraBold)},
        text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("تمام پیامک‌های موجود را به تفکیک مخاطب و تاریخ روی همین گوشی ذخیره و برای جست‌وجو آماده کن. حذف پیام از گوشی نسخهٔ آرشیوی را پاک نمی‌کند.")
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(ai,{ai=it})
                Text("جست‌وجو از چت و صدای Live 1")
            }
            Text("با این انتخاب، هنگام پرسش تا ۳۲ پیام مرتبط برای تحلیل به مدل ارسال می‌شود. آرشیو کامل ارسال نمی‌شود.",style=MaterialTheme.typography.bodySmall)
        }},confirmButton={Button({permissions.launch(arrayOf(Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS))}) {Text("تحلیل و دریافت تمام پیامک‌ها")}},
        dismissButton={TextButton({dismiss()}){Text("بعداً")}})
}

@Composable
internal fun LocalThreads(app:JarvisApplication) {
    val prefs=remember {Imports.prefs(app)}
    val voice=remember {app.getSharedPreferences("voice",0)}
    val status by Imports.progress.collectAsState()
    val revision by Imports.revision.collectAsState()
    var enabled by remember {mutableStateOf(Imports.enabled(app))}
    var ai by remember {mutableStateOf(voice.getBoolean("searchSms",false))}
    var query by remember {mutableStateOf("")}
    var selection by remember {mutableStateOf<String?>(null)}
    var peers by remember {mutableStateOf(listOf<Peer>())}
    var limit by remember { mutableIntStateOf(60) }
    var remove by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    val scope=rememberCoroutineScope()
    val ask=rememberLauncherForActivityResult(RequestMultiplePermissions()) { grants ->
        if(grants[Manifest.permission.READ_SMS]==true) {
            Imports.start(app)
            com.example.service.JarvisBackgroundService.start(app);enabled=true
        } else error="مجوز خواندن پیامک لازم است"
    }
    LaunchedEffect(revision,query,limit) {
        delay(150)
        peers=withContext(Dispatchers.IO) { app.index.peers(query,limit) }
    }
    if(selection!=null) {
        BackHandler {selection=null}
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton({selection=null}){Icon(Icons.Default.ArrowForward,"مخاطب‌ها")}
            Text(if(selection.isNullOrEmpty())"جست‌وجوی کل آرشیو" else "تاریخچهٔ مخاطب",fontWeight=FontWeight.Bold)
        }
        ArchiveSearch(app,selection.orEmpty())
        return
    }
    val colors=MaterialTheme.colorScheme
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=28.dp)) {
        item {
            Surface(color=colors.primary.copy(.08f),shape=RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("حافظهٔ پیامک",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.ExtraBold)
                    Text(error.ifBlank {status.ifBlank {prefs.getString("status","دریافت و تحلیل روی این گوشی").orEmpty()}},style=MaterialTheme.typography.bodyMedium)
                    if("از " in status && "٪" in status || status.contains("تحلیل")) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Button({error="";ask.launch(arrayOf(Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS))},Modifier.fillMaxWidth()) {
                        Text("تحلیل و دریافت تمام پیامک‌ها")
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("جست‌وجو با چت و Live 1",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                        Switch(ai,{ai=it;voice.edit().putBoolean("searchSms",it).apply()})
                    }
                    Text("با فعال‌سازی، هنگام سؤال حداکثر ۳۲ نتیجه به مدل فرستاده می‌شود.",style=MaterialTheme.typography.bodySmall)
                    Row {
                        if(enabled) TextButton({Imports.pause(app);enabled=false}){Text("توقف همگام‌سازی")}
                        TextButton({remove=true}){Text("حذف آرشیو")}
                    }
                }
            }
        }
        item {
            OutlinedTextField(query,{query=it;limit=60},Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(20.dp),
                placeholder={Text("نام یا شمارهٔ مخاطب")},leadingIcon={Icon(Icons.Default.Search,null)})
            TextButton({selection=""}) {Text("جست‌وجو در متن پیام‌ها و انتخاب روز")}
        }
        items(peers,key={it.key}) {peer->
            Surface(onClick={selection=peer.key},shape=RoundedCornerShape(18.dp),color=colors.surface) {
                Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Surface(shape=CircleShape,color=colors.secondary.copy(.14f)) {
                        Text(peer.name.take(1),Modifier.padding(14.dp),color=colors.secondary,fontWeight=FontWeight.Black)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(peer.name,fontWeight=FontWeight.Bold)
                        if(peer.hints.isNotBlank()) Text(peer.hints,style=MaterialTheme.typography.labelMedium,color=colors.secondary,maxLines=2)
                        Text("ارسال ${peer.sent}    دریافت ${peer.count-peer.sent}",style=MaterialTheme.typography.labelMedium)
                        Text("${peer.count} پیام • ${peer.days} روز",color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                    }
                    Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(Date(peer.last)),style=MaterialTheme.typography.labelMedium)
                }
            }
        }
        if(limit==peers.size) item {TextButton({limit+=60}){Text("مخاطب‌های بیشتر")}}
    }
    if(remove) AlertDialog(onDismissRequest={remove=false},title={Text("آرشیو جست‌وجو حذف شود؟")},
        text={Text("پیام‌های اصلی، تاریخچهٔ پاسخ خودکار و گفتگوهای قبلی دستیار باقی می‌مانند.")},
        confirmButton={TextButton({
            remove=false;enabled=false;ai=false;Imports.pause(app)
            voice.edit().putBoolean("searchSms",false).apply()
            scope.launch {
                withContext(Dispatchers.IO) {
                    androidx.work.WorkManager.getInstance(app).cancelUniqueWork(Imports.JOB).result.get()
                    app.index.clear()
                    prefs.edit().clear().putBoolean("shown",true).apply()
                }
                Imports.progress.value="آرشیو حذف شد"
                Imports.revision.value=System.currentTimeMillis()
            }
        }){Text("حذف")}},dismissButton={TextButton({remove=false}){Text("لغو")}})
}
