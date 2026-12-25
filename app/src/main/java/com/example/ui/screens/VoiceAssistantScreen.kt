package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.State
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import com.example.JarvisApplication
import com.example.voice.*
import kotlinx.coroutines.launch

@Composable
fun VoiceAssistantScreen(onClose:()->Unit) {
    val app = LocalContext.current.applicationContext as JarvisApplication
    val prefs = remember { app.getSharedPreferences("voice",0) }
    var phrase by remember { mutableStateOf(prefs.getString("wake","جارویس").orEmpty()) }
    var learn by remember { mutableStateOf(prefs.getBoolean("learn",false)) }
    var cloud by remember { mutableStateOf(prefs.getBoolean("cloud",false)) }
    val scope = rememberCoroutineScope()
    val controller = remember { VoiceAssistantController(app,scope) }
    var state by remember { mutableStateOf(VoiceAssistantController.State()) }
    val running by WakeService.running.collectAsState()
    var wake by remember { mutableStateOf(false) }
    val intent = remember { Intent(app,WakeService::class.java) }
    val enable = remember { Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if(!granted.values.all { it }) state = state.copy(status="مجوز میکروفون و اعلان را بررسی کن")
        else if(wake) {
            prefs.edit().putString("wake",phrase.trim()).apply()
            runCatching { ContextCompat.startForegroundService(app,intent.putExtra("phrase",phrase.trim())) }
                .onFailure { state=state.copy(status="شروع فراخوان ممکن نشد") }
        } else controller.start()
    }
    DisposableEffect(controller) {
        controller.onState = { state=it }
        onDispose { controller.onState={}; controller.stop() }
    }
    BackHandler { onClose() }
    var page by remember { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.tertiary.copy(alpha=.09f),colors.background))).padding(horizontal=18.dp)) {
        Row(Modifier.fillMaxWidth().height(60.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("J A R V I S",Modifier.weight(1f),color=colors.secondary,fontWeight=FontWeight.Bold,letterSpacing=3.sp)
            IconButton(onClick=onClose) { Icon(Icons.Default.Close,"بستن") }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("گفتگو","پیامک‌ها","ضبط‌ها").forEachIndexed { i,title ->
                FilterChip(page==i,{controller.stop(); page=i},{Text(title)},Modifier.weight(1f))
            }
        }
        if(page==1) { ArchiveSearch(app); return@Column }
        if(page==2) { Recordings(app); return@Column }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)) {
            val pulse: State<Float> = if(state.busy) rememberInfiniteTransition(label="voice").animateFloat(.35f,1f,
                infiniteRepeatable(tween(880),RepeatMode.Reverse), label="pulse") else remember { mutableFloatStateOf(.45f) }
            Box(Modifier.size(174.dp),contentAlignment=Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension/2
                    drawCircle(Brush.radialGradient(listOf(colors.tertiary.copy(alpha=.25f*pulse.value),Color.Transparent)))
                    drawCircle(colors.tertiary.copy(alpha=pulse.value),r*.83f,style=Stroke(1.dp.toPx()))
                    repeat(60) { i -> drawArc(if(i%5==0) colors.secondary else colors.tertiary.copy(alpha=.42f),i*6f,3f,false,style=Stroke(if(i%5==0) 4.dp.toPx() else 1.dp.toPx())) }
                }
                FilledIconButton({
                    if(state.busy) controller.stop() else { wake=false; ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
                },Modifier.size(104.dp), enabled=!running,shape=CircleShape) {
                    Icon(if(state.busy) Icons.Default.Stop else Icons.Default.Mic, if(state.busy)"توقف" else "گفتگو",Modifier.size(42.dp))
                }
            }
            Text(if(running) "منتظر «$phrase»" else state.status,style=MaterialTheme.typography.titleMedium)
            if(state.userText.isNotBlank()) Text(state.userText,color=colors.onSurfaceVariant)
            if(state.assistantText.isNotBlank()) Card(Modifier.fillMaxWidth().animateContentSize()) {
                SelectionContainerText(state.assistantText)
                var saved by remember(state.userText) { mutableStateOf(false) }
                TextButton(enabled=!saved, onClick={
                    val fact=state.userText
                    scope.launch {
                        app.memoryRepository.insertMemory(com.example.data.local.entity.MemoryEntity(
                            title="گفتگوی صوتی", content=fact, source="PRIVATE_ASSISTANT"))
                        saved=true
                    }
                }) { Text(if(saved) "در حافظهٔ دستیار ذخیره شد" else "حرفم را به خاطر بسپار • فقط دستیار") }
                TextButton(onClick={androidx.core.content.ContextCompat.startActivity(app,Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,state.assistantText),null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),null)}) { Text("اشتراک پاسخ") }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("صدای طبیعی Gemini",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                Switch(cloud,{cloud=it;prefs.edit().putBoolean("cloud",it).apply()})
            }
            Text("با فعال‌سازی، متن پاسخ برای تبدیل به صدا به گوگل فرستاده می‌شود. در صورت خطا از صدای گوشی استفاده می‌شود.",style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("یادگیری از چت و صدا",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                Switch(learn,{ learn=it; prefs.edit().putBoolean("learn",it).apply() })
            }
            Text("با یک درخواست اضافه به مدل، ترجیح‌های صریح از حرف‌های خودت در حافظهٔ دستیار ذخیره می‌شوند. از مدیریت حافظه می‌توانی آن‌ها را پاک کنی. در پاسخ خودکار پیامک استفاده نمی‌شوند.",style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(phrase,{phrase=it.take(40)},Modifier.fillMaxWidth(),enabled=!running,singleLine=true,label={Text("عبارت فراخوان")})
            OutlinedButton({
                if(running) app.stopService(intent)
                else {
                    wake=true
                    ask.launch(if(Build.VERSION.SDK_INT>=33) arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO))
                }
            },Modifier.fillMaxWidth(),enabled=running || (enable && phrase.isNotBlank() && !state.busy)) {
                Text(if(running) "توقف فراخوان" else "فعال‌سازی فراخوان آزمایشی")
            }
            Text(if(enable) "فقط با قفل باز و بستهٔ فارسی آفلاین. میکروفون در پس‌زمینه فعال می‌ماند و مصرف باتری بیشتر می‌شود." else "تشخیص محلی گفتار روی این دستگاه در دسترس نیست.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable
private fun SelectionContainerText(value:String) {
    androidx.compose.foundation.text.selection.SelectionContainer { Text(value,Modifier.padding(16.dp),lineHeight=27.sp) }
}
