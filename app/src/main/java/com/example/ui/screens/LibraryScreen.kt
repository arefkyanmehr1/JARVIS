package com.example.ui.screens

import android.content.SharedPreferences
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
internal fun onlineSmsEnabled(prefs: SharedPreferences): State<Boolean> {
    val value=remember(prefs) { mutableStateOf(prefs.getBoolean("searchSms",false)) }
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { settings,key ->
            if(key=="searchSms" || key==null) value.value=settings.getBoolean("searchSms",false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        value.value=prefs.getBoolean("searchSms",false)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

@Composable
internal fun ArchiveWelcome(content:@Composable ()->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val prefs=remember { Imports.prefs(app) }
    val voice=remember { app.getSharedPreferences("voice",0) }
    var show by remember { mutableStateOf(!prefs.getBoolean("intro2",false)) }
    if(!show) { content();return }
    val status by Imports.progress.collectAsState()
    val revision by Imports.revision.collectAsState()
    val ai by onlineSmsEnabled(voice)
    var denied by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var running by remember { mutableStateOf(Imports.enabled(app)) }
    val ready=remember(revision,status,running){prefs.getBoolean("ready",false)}
    val failed=status.contains("ناقص") || status.contains("کافی نیست") || status.contains("بررسی کن")
    fun enter(){
        prefs.edit().putBoolean("intro2",true).apply()
        show=false
    }
    val permissions=rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        denied=app.checkSelfPermission(Manifest.permission.READ_SMS)!=android.content.pm.PackageManager.PERMISSION_GRANTED
        if(!denied) {
            running=true
            Imports.start(app)
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement=Arrangement.spacedBy(18.dp)) {
            Text("J A R V I S",color=MaterialTheme.colorScheme.secondary,fontWeight=FontWeight.Black)
            Surface(shape=CircleShape,color=MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.Sms,null,Modifier.padding(20.dp).size(38.dp))
            }
            Text("خواندن پیام‌ها",fontSize=30.sp,fontWeight=FontWeight.Black)
            Text("همهٔ پیامک‌های ارسالی و دریافتی این گوشی را به تفکیک اسم، شماره و تاریخ در حافظهٔ جارویس ذخیره کن. با مجوز مخاطبین، نام ذخیره‌شده هم کنار شماره می‌آید.")
            Card(shape=RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(if(ready) "حافظه آماده است" else "تحلیل روی همین گوشی",fontWeight=FontWeight.Bold)
                    Text(if(running || ready) status.ifBlank { prefs.getString("status",null) ?: "در انتظار ادامهٔ دریافت…" }
                        else "دسته‌بندی گفتگوها، شمارش پیام‌ها و استخراج واژه‌های پرتکرار")
                    if(running && !ready && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("بعد از تحلیل می‌توانی در چت آخرین پیام یک مخاطب را بدون اینترنت بپرسی.",style=MaterialTheme.typography.bodyMedium)
                }
            }
            Text("فقط SMS، بدون چت پیام‌رسان‌ها. حذف پیامک از گوشی نسخهٔ ذخیره‌شده را پاک نمی‌کند. حذف آرشیو از بخش پیامک ممکن است.",style=MaterialTheme.typography.bodySmall)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("تحلیل آنلاین پیامک در چت و Live 1",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                Switch(ai,{voice.edit().putBoolean("searchSms",it).apply()})
            }
            Text("فعال‌سازی اختیاری است. هنگام پرسش حداکثر ۶۴ پیام مرتبط به مدل می‌رود؛ اگر خاموشش کنی، جست‌وجو فقط روی گوشی انجام می‌شود و هیچ پیامی به مدل فرستاده نمی‌شود.",style=MaterialTheme.typography.bodySmall)
            if(denied) {
                Text("برای دریافت، مجوز خواندن پیامک لازم است. مجوز مخاطبین برای افزودن نام‌ها اختیاری است.",color=MaterialTheme.colorScheme.error)
                TextButton({app.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:"+app.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))}) {Text("تنظیمات مجوزها")}
            }
            if(ready) Button({enter()},Modifier.fillMaxWidth().heightIn(min=54.dp)){Text("ورود به جارویس")}
            else {
                if(!running || failed || status.isBlank()) Button({
                    permissions.launch(arrayOf(Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS))
                },Modifier.fillMaxWidth().heightIn(min=54.dp)){Text(if(failed || denied || running)"تلاش دوباره" else "خواندن و تحلیل تمام پیامک‌ها")}
                TextButton({enter()},Modifier.fillMaxWidth()){Text(if(running && !failed)"ورود و ادامه در پس‌زمینه" else "بعداً از بخش پیامک")}
            }
        }
    }
}

@Composable
internal fun LocalThreads(app:JarvisApplication) {
    val prefs=remember {Imports.prefs(app)}
    val voice=remember {app.getSharedPreferences("voice",0)}
    val status by Imports.progress.collectAsState()
    val revision by Imports.revision.collectAsState()
    var enabled by remember {mutableStateOf(Imports.enabled(app))}
    val ai by onlineSmsEnabled(voice)
    var proposals by remember { mutableStateOf(emptyList<Suggestion>()) }
    var review by remember { mutableStateOf(false) }
    var health by remember {mutableStateOf("")}
    LaunchedEffect(revision) {proposals=withContext(Dispatchers.IO){app.index.suggestions(true)}}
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
    if(review) {
        BackHandler {review=false}
        LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            item {TextButton({review=false}) {Text("بازگشت به پیام‌ها")}}
            items(proposals) { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(s.alias+" • "+s.peer,fontWeight=FontWeight.Bold)
                        Text("نشانه‌ها: "+s.count+" • "+when(s.state){1->"تأیید شده";0->"رد شده";else->"پیشنهاد"})
                        Text(s.sample)
                        Row {
                            for(accept in listOf(true,false)) TextButton(onClick={
                                scope.launch {
                                    withContext(Dispatchers.IO) {app.index.decide(s,accept)}
                                    Imports.revision.value=System.currentTimeMillis()
                                }
                            },enabled=s.state!=(if(accept)1 else 0)) { Text(if(accept)"تأیید نام" else "رد نام") }
                        }
                    }
                }
            }
        }
        return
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
                    OutlinedButton(onClick={scope.launch {
                        health=app.archiveStatus()
                        if(localArchiveReady(app)) {
                            val probe=withContext(Dispatchers.IO){app.index.find(Filter(),1).isNotEmpty()}
                            health+=if(probe)"\nآزمایش خواندن محلی موفق بود." else "\nپیامی برای آزمایش وجود ندارد."
                        }
                    }}) {Text("بررسی دسترسی و آزمایش جست‌وجو")}
                    if(health.isNotEmpty()) Text(health)
                    if(proposals.isNotEmpty()) TextButton({review=!review}) { Text("بررسی پیشنهاد نام • "+proposals.count {it.state<0}) }
                    Text(error.ifBlank {status.ifBlank {prefs.getString("status","دریافت و تحلیل روی این گوشی").orEmpty()}},style=MaterialTheme.typography.bodyMedium)
                    if("از " in status && "٪" in status || status.contains("تحلیل")) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Button({error="";ask.launch(arrayOf(Manifest.permission.READ_SMS,Manifest.permission.READ_CONTACTS))},Modifier.fillMaxWidth()) {
                        Text("تحلیل و دریافت تمام پیامک‌ها")
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("تحلیل آنلاین پیامک در چت و Live 1",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                        Switch(ai,{voice.edit().putBoolean("searchSms",it).apply()})
                    }
                    Text("جست‌وجوی چت روی گوشی انجام می‌شود. با روشن کردن تحلیل آنلاین، تا ۶۴ پیام مرتبط برای مدل فرستاده می‌شود.",style=MaterialTheme.typography.bodySmall)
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
                    Text(solarFormat().format(Date(peer.last)).substringBefore(" "),style=MaterialTheme.typography.labelMedium)
                }
            }
        }
        if(limit==peers.size) item {TextButton({limit+=60}){Text("مخاطب‌های بیشتر")}}
    }
    if(remove) AlertDialog(onDismissRequest={remove=false},title={Text("آرشیو جست‌وجو حذف شود؟")},
        text={Text("پیام‌های اصلی، تاریخچهٔ پاسخ خودکار و گفتگوهای قبلی دستیار باقی می‌مانند.")},
        confirmButton={TextButton({
            remove=false;enabled=false;Imports.pause(app)
            voice.edit().putBoolean("searchSms",false).apply()
            scope.launch {
                withContext(Dispatchers.IO) {
                    androidx.work.WorkManager.getInstance(app).cancelUniqueWork(Imports.JOB).result.get()
                    app.index.clear()
                    prefs.edit().clear().putBoolean("intro2",true).apply()
                }
                Imports.progress.value="آرشیو حذف شد"
                Imports.revision.value=System.currentTimeMillis()
            }
        }){Text("حذف")}},dismissButton={TextButton({remove=false}){Text("لغو")}})
}
