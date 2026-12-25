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
    val motion=rememberInfiniteTransition(label="reactor")
    val angle=motion.animateFloat(0f,360f,infiniteRepeatable(tween(18000,easing=LinearEasing)),label="sweep")
    val color=when(phase) { "waiting","connect","prepare"->gold; "speak"->Color(0xFF91FFD5); else->ice }
    Box(Modifier.fillMaxWidth(.78f).widthIn(max=295.dp).aspectRatio(1f),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r=size.minDimension/2
            val a=angle.value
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
fun VoiceAssistantScreen(onClose:()->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val prefs=remember { app.getSharedPreferences("voice",0) }
    val state by WakeService.state.collectAsState()
    val busy=state.mode.isNotEmpty()
    var pending by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(0) }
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
    BackHandler { if(page==0) onClose() else page=0 }
    JarvisTheme(darkTheme=true,iron=true) {
        val bg=Color(0xFF061019)
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102331),bg,Color(0xFF08141E)))).padding(horizontal=18.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("J A R V I S",Modifier.weight(1f),color=gold,fontWeight=FontWeight.Bold,letterSpacing=3.sp)
                Text("GEMINI LIVE",color=ice,fontSize=11.sp,letterSpacing=1.sp)
                IconButton({if(page==0) onClose() else page=0}) {Icon(Icons.Default.Close,"بستن",tint=pale)}
            }
            if(page==1) {ArchiveSearch(app);return@Column}
            if(page==2) {Recordings(app);return@Column}
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=32.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Reactor(state.phase,busy) {start(WakeService.TALK)}
                Text(notice.ifBlank {state.status},fontSize=21.sp,fontWeight=FontWeight.Bold,color=Color.White,textAlign=TextAlign.Center)
                Text(state.detail.ifBlank {if(busy)"برای توقف، مرکز حلقه را بزن" else "بعد از بوق صحبت کن • بعد از جواب ادامه بده"},
                    color=pale,fontSize=13.sp,textAlign=TextAlign.Center)
                if(app.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC)==0)
                    Text("صدای رسانه بسته است. ولوم را بالا ببر.",color=gold)
                Surface(color=Color(0xFF102432),shape=RoundedCornerShape(24.dp),border=BorderStroke(1.dp,ice.copy(.2f))) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("فراخوان با صدای من",fontWeight=FontWeight.Bold,color=Color.White,fontSize=17.sp)
                        Text(if(trained)"عبارت ثبت شده را بگو، مکث کن و بعد از بوق سؤال بپرس. با خروج از برنامه فراخوان فعال می‌ماند."
                        else "سه بار یک عبارت ثابت مثل «هی جارویس» را با صدای خودت بگو. الگوی صدا فقط روی گوشی می‌ماند.",color=pale,fontSize=13.sp,lineHeight=22.sp)
                        Button({start(if(trained) WakeService.ARM else WakeService.TRAIN)},Modifier.fillMaxWidth().heightIn(min=50.dp),
                            colors=ButtonDefaults.buttonColors(containerColor=if(busy) Color(0xFFFF917E) else ice,contentColor=bg)) {
                            Text(if(busy) "توقف میکروفون" else if(trained) "فعال‌سازی فراخوان پس‌زمینه" else "ثبت عبارت با سه نمونه",fontWeight=FontWeight.Bold)
                        }
                        if(trained && !busy) Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                            TextButton({start(WakeService.TRAIN)}) {Text("ثبت دوباره",color=ice)}
                            TextButton({trained=!java.io.File(app.noBackupFilesDir,"wake-v2").delete()}) {Text("حذف الگو",color=pale)}
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("گفتگوی عمومی با قفل بسته",Modifier.weight(1f),color=Color.White,fontSize=14.sp)
                            Switch(locked,{locked=it;prefs.edit().putBoolean("locked",it).apply()},enabled=!busy)
                        }
                        Text("در حالت قفل هر فردی که فراخوان را فعال کند می‌تواند گفتگو کند. حافظه و چت‌های قبلی در این حالت استفاده نمی‌شوند.",fontSize=12.sp,color=pale)
                    }
                }
                Text("در انتظار فراخوان، میکروفون فعال است و باتری مصرف می‌کند. بعد از بوق، صدا مستقیم به Google Gemini Live می‌رود. پس از حدود ۹ ثانیه سکوت مکالمه تمام می‌شود. تشخیص ممکن است اشتباه کند.",color=pale,fontSize=12.sp,lineHeight=20.sp)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("یادگیری از گفتگوی شخصی",Modifier.weight(1f),color=Color.White)
                    Switch(learn,{learn=it;prefs.edit().putBoolean("learn",it).apply()})
                }
                Text("برای تشخیص ترجیحات، متن حرفت در یک درخواست اضافه به مدل فرستاده می‌شود.",fontSize=12.sp,color=pale)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({page=1},Modifier.weight(1f)) {Text("پیامک‌ها",color=ice)}
                    OutlinedButton({page=2},Modifier.weight(1f)) {Text("ضبط‌ها",color=ice)}
                }
            }
        }
    }
}
