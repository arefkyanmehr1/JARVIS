package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import com.example.JarvisApplication
import com.example.voice.WakeService
import com.example.ui.theme.JarvisTheme

private val ice=Color(0xFF6CE9FF)
private val gold=Color(0xFFFFCA79)
private val pale=Color(0xFFA7BDCE)

@Composable
private fun Reactor(phase:String,active:Boolean,press:()->Unit) {
    val input by WakeService.level.collectAsState()
    val power=animateFloatAsState(input, tween(100),label="level")
    val angle=if(active) rememberInfiniteTransition(label="reactor").animateFloat(0f,360f,infiniteRepeatable(tween(18000,easing=LinearEasing)),label="sweep") else null
    val ice=MaterialTheme.colorScheme.tertiary
    val gold=MaterialTheme.colorScheme.secondary
    val color=when(phase) { "waiting","connect","prepare"->gold; "speak"->Color(0xFF91FFD5); else->ice }
    Box(Modifier.widthIn(max=300.dp).fillMaxWidth(.82f).aspectRatio(1f),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r=size.minDimension/2
            val a=angle?.value ?: 15f
            val v=power.value.coerceIn(0f,1f)
            drawCircle(Brush.radialGradient(listOf(color.copy(.4f),color.copy(.11f),Color.Transparent),radius=r))
            fun ring(scale:Float,width:Float,c:Color) = drawCircle(c,r*scale,style=Stroke(width.dp.toPx()))
            fun arc(scale:Float,from:Float,length:Float,width:Float,c:Color) {
                val rad=r*scale
                drawArc(c,from,length,false,center-Offset(rad,rad),Size(2*rad,2*rad),style=Stroke(width.dp.toPx(),cap=StrokeCap.Round))
            }
            ring(.96f,.7f,color.copy(.19f))
            ring(.79f,1f,color.copy(.36f))
            repeat(90) { i ->
                rotate(i*4f) {
                    val h=if(i%5==0) .065f else .024f
                    drawLine(if(i%5==0) gold else color.copy(.55f),Offset(center.x,center.y-r*.935f),
                        Offset(center.x,center.y-r*(.935f-h)),1.3.dp.toPx())
                }
            }
            repeat(3) { i ->
                arc(.83f,a+i*120f,72f,2f,color)
                arc(.83f,a+i*120f+80,9f,2f,gold)
                arc(.71f,-a+i*120f,94f,4f,color.copy(.62f))
            }
            repeat(36) { i ->
                val h=.048f+v*(.08f+.08f*kotlin.math.sin(i*2.05f+a))
                rotate(i*10f) {
                    drawLine(color.copy(.8f),Offset(center.x,center.y-r*.51f),Offset(center.x,center.y-r*(.51f+h)),3.dp.toPx(),StrokeCap.Round)
                }
            }
            ring(.44f+v*.05f,1.5f,color)
            drawCircle(Brush.radialGradient(listOf(color,Color.White),radius=r*.55f),r*.395f)
        }
        IconButton(press,Modifier.fillMaxSize(.76f)) {
            Icon(if(active) Icons.Default.Stop else Icons.Default.Mic,if(active)"توقف" else "شروع مکالمه",Modifier.size(46.dp),tint=Color(0xFF062333))
        }
    }
}

@Composable
fun VoiceAssistantScreen(vm:com.example.ui.JarvisViewModel,agenda:()->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val prefs=remember { app.getSharedPreferences("voice",0) }
    val state by WakeService.state.collectAsState()
    val archiveRevision by com.example.archive.Imports.revision.collectAsState()
    val archiveStatus by com.example.archive.Imports.progress.collectAsState()
    val busy=state.mode.isNotEmpty()
    val results by com.example.voice.VoiceSms.latest.collectAsState()
    var preview by remember { mutableStateOf(false) }
    val context=LocalContext.current
    if(preview) AlertDialog(onDismissRequest={preview=false},title={Text("نتایج پیامک")},text={
        androidx.compose.foundation.lazy.LazyColumn {
            items(results.size) { i ->
                Text(results[i],Modifier.padding(top=10.dp))
                TextButton({
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,results[i]),null))
                }) {Text("انتخاب گیرنده و اشتراک")}
            }
        }
    },confirmButton={TextButton({preview=false}){Text("بستن")}})
    var pending by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var speaker by remember {mutableStateOf(prefs.getString("speaker","Puck") ?: "Puck")}
    var simultaneous by remember {mutableStateOf(false)}
    var sms by remember(archiveRevision, archiveStatus) {mutableStateOf(prefs.getBoolean("searchSms",false))}
    val autoReply by vm.isAutoReplyEnabled.collectAsState()
    val keys by vm.allApiKeys.collectAsState()
    val allowSearch=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val granted=grants[Manifest.permission.READ_SMS]==true
        if(!granted) notice="مجوز خواندن پیامک داده نشد؛ آرشیو محلی در دسترس نیست"
        else notice="مجوز خواندن پیامک فعال است. ارسال پیامها به مدل آنلاین فقط با کلید جداگانهٔ زیر روشن میشود"
    }
    val colors=MaterialTheme.colorScheme
    val pale=colors.onSurfaceVariant
    val ice=colors.primary
    val gold=colors.secondary
    val bg=colors.onPrimary
    var learn by remember { mutableStateOf(prefs.getBoolean("learn",false)) }
    var locked by remember { mutableStateOf(prefs.getBoolean("locked",false)) }
    var trained by remember { mutableStateOf(WakeService.trained(app)) }
    LaunchedEffect(state.mode) { trained=WakeService.trained(app) }
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if(permissions[Manifest.permission.RECORD_AUDIO]!=true) notice="برای شنیدن، مجوز میکروفون را روشن کن"
        else if(permissions[Manifest.permission.POST_NOTIFICATIONS]==false && pending==WakeService.ARM)
            notice="برای فراخوان، مجوز اعلان را فعال کن تا بتوانی میکروفون را متوقف کنی"
        else runCatching {
            ContextCompat.startForegroundService(app,Intent(app,WakeService::class.java).setAction(pending))
        }.onFailure { notice="شروع سرویس ممکن نشد. برنامه را دوباره باز کن." }
    }
    fun start(mode:String) {
        notice=""
        if(busy) { app.stopService(Intent(app,WakeService::class.java));return }
        pending=mode
        ask.launch(if(Build.VERSION.SDK_INT>=33) arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO))
    }
    Column(Modifier.fillMaxSize().padding(horizontal=17.dp).verticalScroll(rememberScrollState()).padding(bottom=24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Gemini Live 1","Duplex 1").forEachIndexed { i,name ->
                val selected=simultaneous==(i==1)
                Surface(onClick={ simultaneous=i==1 },enabled=!busy,modifier=Modifier.weight(1f),
                    color=if(selected) colors.primary.copy(.16f) else colors.surface,shape=RoundedCornerShape(18.dp),
                    border=BorderStroke(1.dp,if(selected)colors.primary else colors.outline.copy(.5f))) {
                    Text(name,Modifier.padding(vertical=12.dp),color=if(selected)colors.primary else pale,textAlign=TextAlign.Center,fontWeight=FontWeight.Bold)
                }
            }
        }
        if(simultaneous) Text("گفتگوی هم‌زمان • آزمایشی برای فارسی. تا سه دقیقه تمام صدای میکروفون به گوگل می‌رود. هدفون پیشنهاد می‌شود. با خروج از صفحه قطع می‌شود.",color=gold,fontSize=12.sp)
        if(archiveStatus.isNotBlank()) Text(archiveStatus,color=pale,style=MaterialTheme.typography.labelMedium)
        if(keys.none { it.isGemini() }) TextButton({vm.navigateToSubScreen(com.example.ui.navigation.SubScreen.ApiManager)}) {Text("اتصال به Gemini • افزودن کلید")}
        Reactor(state.phase,busy) {start(if(simultaneous) WakeService.DUPLEX else WakeService.TALK)}
                Text(notice.ifBlank {state.status},fontSize=20.sp,fontWeight=FontWeight.ExtraBold,color=colors.onSurface,textAlign=TextAlign.Center)
                Text(state.detail.ifBlank {if(busy)"برای توقف، مرکز حلقه را بزن" else "بعد از بوق صحبت کن • بعد از جواب ادامه بده"},
                    color=pale,fontSize=13.sp,textAlign=TextAlign.Center)
                if(results.isNotEmpty()) TextButton({preview=true}) {Text("مشاهده و اشتراک پیام‌های پیدا شده")}
                if(app.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC)==0)
                    Text("صدای رسانه بسته است. ولوم را بالا ببر.",color=gold)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            OutlinedButton(agenda,Modifier.weight(1f)) {Icon(Icons.Default.Alarm,null);Spacer(Modifier.width(6.dp));Text("یادآورها")}
            OutlinedButton({vm.navigateToSubScreen(com.example.ui.navigation.SubScreen.MemoryManager)},Modifier.weight(1f)) {Icon(Icons.Default.Psychology,null);Spacer(Modifier.width(6.dp));Text("حافظه")}
        }
        if(!simultaneous) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("صدا",fontWeight=FontWeight.Bold)
            listOf("Puck","Charon","Kore").forEach {name->
                FilterChip(speaker==name,{speaker=name;prefs.edit().putString("speaker",name).apply()},{Text(name,fontSize=12.sp)},enabled=!busy)
            }
        }
                Surface(color=colors.surface,shape=RoundedCornerShape(24.dp),border=BorderStroke(1.dp,ice.copy(.2f))) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("فراخوان با صدای من",fontWeight=FontWeight.Bold,color=colors.onSurface,fontSize=17.sp)
                        Text(if(trained)"عبارت ثبت شده را بگو، مکث کن و بعد از بوق سؤال بپرس. با خروج از برنامه فراخوان فعال می‌ماند."
                        else "سه بار یک عبارت ثابت مثل «هی جارویس» را با صدای خودت بگو. الگوی صدا فقط روی گوشی می‌ماند.",color=pale,fontSize=13.sp,lineHeight=22.sp)
                        Button({start(if(trained) WakeService.ARM else WakeService.TRAIN)},Modifier.fillMaxWidth().heightIn(min=50.dp),
                            colors=ButtonDefaults.buttonColors(containerColor=if(busy) Color(0xFFFF917E) else ice,contentColor=if(busy)Color.Black else bg)) {
                            Text(if(busy) "توقف میکروفون" else if(trained) "فعال‌سازی فراخوان پس‌زمینه" else "ثبت عبارت با سه نمونه",fontWeight=FontWeight.Bold)
                        }
                        if(trained && !busy) Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                            TextButton({start(WakeService.TRAIN)}) {Text("ثبت دوباره",color=ice)}
                            TextButton({trained=!java.io.File(app.noBackupFilesDir,"wake-v2").delete()}) {Text("حذف الگو",color=pale)}
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("گفتگوی عمومی با قفل بسته",Modifier.weight(1f),color=colors.onSurface,fontSize=14.sp)
                            Switch(locked,{locked=it;prefs.edit().putBoolean("locked",it).apply()},enabled=!busy)
                        }
                        Text("در حالت قفل هر فردی که فراخوان را فعال کند می‌تواند گفتگو کند. حافظه و چت‌های قبلی در این حالت استفاده نمی‌شوند.",fontSize=12.sp,color=pale)
                    }
                }
                Text("در انتظار فراخوان، میکروفون فعال است و باتری مصرف می‌کند. بعد از بوق، صدا مستقیم به Google Gemini Live می‌رود. پس از حدود ۹ ثانیه سکوت مکالمه تمام می‌شود. تشخیص ممکن است اشتباه کند.",color=pale,fontSize=12.sp,lineHeight=20.sp)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("یادگیری از گفتگوی شخصی",Modifier.weight(1f),color=colors.onSurface)
                    Switch(learn,{learn=it;prefs.edit().putBoolean("learn",it).apply()})
                }
                Text("برای تشخیص ترجیحات، متن حرفت در یک درخواست اضافه به مدل فرستاده می‌شود.",fontSize=12.sp,color=pale)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("دسترسی هوش مصنوعی به آرشیو محلی (چت و Live 1)",Modifier.weight(1f),color=colors.onSurface)
                    Switch(sms,{
                        if(it) allowSearch.launch(arrayOf(Manifest.permission.READ_SMS))
                        else {sms=false;prefs.edit().putBoolean("searchSms",false).apply()}
                    },enabled=!busy)
                }
                Text("فقط با قفل باز، اگر دربارهٔ مکالمه یا پیامکی سؤال کنی، حداکثر ۶۴ نتیجهٔ مرتبط به مدل ارسال می‌شود. برای فرستادن پیام باید خودت تأیید کنی.",fontSize=12.sp,color=pale)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("پاسخ خودکار به پیامک‌ها",Modifier.weight(1f),color=colors.onSurface,fontWeight=FontWeight.Bold)
                    Switch(autoReply,{vm.setAutoReplyEnabled(it)},enabled=!busy)
                }
                Text("با خاموش کردن، جارویس پیامک‌های ورودی را ذخیره و تحلیل می‌کند ولی برای هیچ‌کس پیامک پاسخ نمی‌فرستد.",fontSize=12.sp,color=pale)
    }
}
