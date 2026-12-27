package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.JarvisApplication
import com.example.archive.archiveStatus
import com.example.archive.Imports
import com.example.ui.JarvisViewModel
import com.example.ui.navigation.*
import com.example.voice.WakeService

private val tabs=listOf("جارویس" to Icons.Default.GraphicEq,"گفتگو" to Icons.Default.Forum,
    "پیامک" to Icons.Default.Sms,"تماس" to Icons.Default.Call,"تنظیمات" to Icons.Default.Tune)

@Composable
fun Shell(vm:JarvisViewModel,openAgenda:Boolean=false,openVoice:Boolean=false,request:()->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val tones=MaterialTheme.colorScheme
    val sub by vm.activeSubScreen.collectAsState()
    val audio by WakeService.state.collectAsState()
    var page by rememberSaveable {mutableIntStateOf(0)}
    var detail by rememberSaveable {mutableStateOf(if(openAgenda)"یادآورها" else "")}
    LaunchedEffect(openVoice) { if(openVoice) { page=0; detail="" } }
    val stateHolder=rememberSaveableStateHolder()
    fun back() {
        when {
            sub!=null->vm.navigateBack()
            detail.isNotEmpty()->detail=""
            else->page=0
        }
    }
    BackHandler(page!=0 || detail!="" || sub!=null) { back() }
    Scaffold(containerColor=tones.background,modifier=Modifier.imePadding(),bottomBar={
        if(sub==null && detail=="") Surface(color=tones.surface,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp),
            border=BorderStroke(.6.dp,tones.outline.copy(.42f))) {
            Row(Modifier.navigationBarsPadding().padding(horizontal=6.dp,vertical=8.dp)) {
                tabs.forEachIndexed { index,tab ->
                    val selected=page==index
                    val tint by animateColorAsState(if(selected) tones.primary else tones.onSurfaceVariant,label="nav")
                    Surface(onClick={page=index},modifier=Modifier.weight(1f),shape=RoundedCornerShape(18.dp),
                        color=if(selected) tones.primary.copy(.13f) else Color.Transparent) {
                        Column(Modifier.padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Icon(tab.second,null,tint=tint,modifier=Modifier.size(23.dp))
                            Text(tab.first,color=tint,fontSize=11.sp,maxLines=1,fontWeight=if(selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
            if(sub==null) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).height(62.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(detail!="") IconButton({back()}) {Icon(Icons.Default.ArrowForward,"بازگشت")}
                    Column(Modifier.weight(1f)) {
                        Text(detail.ifEmpty { if(page==0)"J A R V I S" else tabs[page].first },
                            color=if(page==0 && detail=="") tones.secondary else tones.onBackground,
                            fontWeight=FontWeight.ExtraBold,fontSize=20.sp)
                        if(detail=="") Text(listOf("دستیار صوتی","تاریخچهٔ شخصی","پیام‌های گوشی","آرشیو صوتی محلی","مدل، دسترسی و ظاهر")[page],
                            color=tones.onSurfaceVariant,fontSize=11.sp)
                    }
                    if(audio.mode!="") TextButton({page=0;detail=""}) { Icon(Icons.Default.Mic,"میکروفون فعال") }
                    if(detail=="") IconButton({detail="یادآورها"}) { Icon(Icons.Default.NotificationsActive,"یادآورها",tint=tones.primary) }
                    if(detail=="") IconButton({vm.navigateToSubScreen(if(page==1)SubScreen.MemoryManager else SubScreen.ApiManager)}) {
                        Icon(if(page==1) Icons.Default.Psychology else Icons.Default.Key,if(page==1)"حافظه" else "کلیدها",tint=tones.secondary)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when(sub) {
                    SubScreen.ApiManager -> ApiManagerScreen(vm)
                    SubScreen.MemoryManager -> MemoryManagerScreen(vm)
                    SubScreen.ActivityLogs -> ActivityLogsScreen(vm)
                    SubScreen.SetupWizard -> SetupWizardScreen(vm,request)
                    null -> when(detail) {
                        "یادآورها" -> Agenda(app)
                        "تنظیمات پیشرفته" -> SettingsScreen(vm)
                        "قوانین" -> RulesScreen(vm)
                        "صف پیام‌ها" -> SmsScreen(vm)
                        "وضعیت سیستم" -> DashboardScreen(vm,{detail="";page=0},request)
                        else -> Crossfade(page,animationSpec=tween(185),label="sections") { index ->
                            stateHolder.SaveableStateProvider(index) {
                                when(index) {
                                    0 -> VoiceAssistantScreen(vm) {detail="یادآورها"}
                                    1 -> Timeline(vm)
                                    2 -> Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
                                        Row(verticalAlignment=Alignment.CenterVertically) {
                                            TextButton({detail="صف پیام‌ها"}) {Text("دریافتی و ارسال")}
                                            TextButton({detail="قوانین"}) {Text("قوانین")}
                                            Spacer(Modifier.weight(1f))
                                            val auto by vm.isAutoReplyEnabled.collectAsState()
                                            Text(if(auto)"خودکار" else "دستی",fontSize=12.sp)
                                            Switch(auto,vm::setAutoReplyEnabled)
                                        }
                                        LocalThreads(app)
                                    }
                                    3 -> Box(Modifier.fillMaxSize().padding(horizontal=16.dp)) { Recordings(app) }
                                    else -> Controls(vm) {detail=it}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Timeline(vm:JarvisViewModel) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val revision by Imports.revision.collectAsState()
    val progress by Imports.progress.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf("بررسی حافظهٔ پیامک…") }
    var inspect by remember { mutableStateOf(false) }
    val online by onlineSmsEnabled(remember(app){app.getSharedPreferences("voice",0)})
    LaunchedEffect(revision,progress,refresh,online) { report=app.archiveStatus() }
    if(inspect) AlertDialog(onDismissRequest={inspect=false},title={Text("حافظهٔ پیامک")},
        text={Text(report)},confirmButton={TextButton({inspect=false}){Text("بستن")}},
        dismissButton={TextButton({refresh++}){Text("بررسی دوباره")}})
    val messages by vm.chatMessages.collectAsState()
    val busy by vm.isChatGenerating.collectAsState()
    val colors=MaterialTheme.colorScheme
    val list=rememberLazyListState()
    val choice by app.index.contactDialog.state.collectAsState()
    val turns=remember(messages) {messages.asReversed()}
    var input by rememberSaveable {mutableStateOf("")}
    var clear by remember {mutableStateOf(false)}
    LaunchedEffect(messages.lastOrNull()?.id) { if(messages.isNotEmpty()) list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("${messages.size} پیام در گفتگوی تو با جارویس",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
            TextButton({clear=true},enabled=messages.isNotEmpty()) {Text("پاک‌کردن")}
        }
        Surface(onClick={refresh++;inspect=true},color=colors.secondaryContainer,shape=RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Default.Sms,"وضعیت پیامک",Modifier.size(18.dp))
                Column(Modifier.weight(1f).padding(horizontal=8.dp)) {
                    Text(report.substringBefore('\n'),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                    if (report.contains("ذخیره‌شده روی این گوشی"))
                        Text(if(online) "تحلیل آنلاین روشن" else "جست‌وجو روی گوشی",style=MaterialTheme.typography.labelSmall)
                }
                Text("v"+com.example.BuildConfig.VERSION_NAME,fontSize=12.sp,fontWeight=FontWeight.Bold)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,reverseLayout=true,
            verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=14.dp)) {
            if(busy) item {LinearProgressIndicator(Modifier.fillMaxWidth())}
            if(turns.isEmpty()) item {Text("صدا یا متن؛ گفتگوها اینجا می‌مانند.",Modifier.padding(18.dp),color=colors.onSurfaceVariant)}
            items(turns,key={it.id}) { msg ->
                val mine=msg.sender=="USER"
                Column(Modifier.fillMaxWidth(),horizontalAlignment=if(mine) Alignment.End else Alignment.Start) {
                    Surface(Modifier.fillMaxWidth(.9f),shape=RoundedCornerShape(20.dp,20.dp,if(mine)4.dp else 20.dp,if(mine)20.dp else 4.dp),
                        color=if(mine) colors.primary.copy(.14f) else colors.surface) {
                        Column(Modifier.padding(15.dp)) {
                            Text(if(mine)"من" else "JARVIS",color=if(mine) colors.primary else colors.secondary,fontWeight=FontWeight.Bold,fontSize=12.sp)
                            SelectionContainer { Text(msg.content,lineHeight=26.sp,fontSize=15.sp,color=if(msg.isError)colors.error else colors.onSurface) }
                            val current=choice
                            if (!busy && current!=null && msg.id==turns.firstOrNull()?.id &&
                                msg.content==com.example.archive.LOCAL_PREFIX+current.prompt()) {
                                current.visible.forEachIndexed { position,option ->
                                    val number=current.first+position+1
                                    OutlinedButton(onClick={vm.sendChatMessage("گزینه "+number)},
                                        modifier=Modifier.fillMaxWidth()) { Text(option.caption) }
                                }
                                if (current.first+current.visible.size<current.options.size)
                                    TextButton({vm.sendChatMessage("گزینه‌های بیشتر")}) {Text("گزینه‌های بیشتر")}
                            }
                            Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(msg.timestamp)),color=colors.onSurfaceVariant,fontSize=11.sp)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(bottom=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(input,{input=it},Modifier.weight(1f),shape=RoundedCornerShape(22.dp),maxLines=5,placeholder={Text("پیام برای جارویس…")})
            FilledIconButton({vm.sendChatMessage(input);input=""},enabled=input.isNotBlank()&&!busy,modifier=Modifier.size(50.dp)) {
                Icon(Icons.Default.ArrowUpward,"ارسال")
            }
        }
    }
    if(clear) AlertDialog(onDismissRequest={clear=false},title={Text("تاریخچهٔ گفتگو پاک شود؟")},
        text={Text("نکته‌های ثبت‌شده در حافظه باقی می‌مانند.")},
        confirmButton={TextButton({vm.clearChat();clear=false}){Text("پاک‌کردن")}},
        dismissButton={TextButton({clear=false}){Text("لغو")}})
}

@Composable
private fun Destination(title:String,hint:String,icon:ImageVector,open:()->Unit) {
    val c=MaterialTheme.colorScheme
    Surface(onClick=open,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(19.dp),color=c.surface) {
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Surface(color=c.primary.copy(.12f),shape=CircleShape) {Icon(icon,null,Modifier.padding(11.dp),tint=c.primary)}
            Column(Modifier.weight(1f)) {
                Text(title,fontWeight=FontWeight.Bold,color=c.onSurface)
                Text(hint,style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronLeft,null,tint=c.onSurfaceVariant)
        }
    }
}

@Composable
private fun Controls(vm:JarvisViewModel,open:(String)->Unit) {
    val theme by vm.themeMode.collectAsState()
    val model by vm.aiModel.collectAsState()
    val colors=MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(16.dp,6.dp,16.dp,32.dp)) {
        item {
            Text("پوسته",style=MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(Triple("IRON","آیرون‌من",Color(0xFF9B202A)),Triple("DARK","نیمه‌شب",Color(0xFF20374E)),Triple("LIGHT","روشن",Color(0xFFFFECCB))).forEach { (id,name,color) ->
                    Surface(onClick={vm.setThemeMode(id)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(18.dp),
                        border=BorderStroke(if(id==theme) 2.dp else .5.dp,if(id==theme) colors.primary else colors.outline)) {
                        Column(Modifier.background(Brush.linearGradient(listOf(color,color.copy(.64f)))).padding(12.dp)) {
                            val fg=if(id=="LIGHT")Color.Black else Color.White
                            Icon(if(id==theme) Icons.Default.CheckCircle else Icons.Default.Circle,null,tint=fg)
                            Spacer(Modifier.height(12.dp))
                            Text(name,fontSize=13.sp,color=fg,fontWeight=FontWeight.Bold)
                        }
                    }
                }
            }
            Text("مدل متن و پیامک",style=MaterialTheme.typography.titleMedium)
            listOf("gemini-3.5-flash-lite" to "Flash-Lite 3.5  ·  اقتصادی","gemini-4-hydrogen" to "Hydrogen  ·  تحلیل").forEach { (id,name) ->
                Row(Modifier.fillMaxWidth().clickable {vm.setAiModel(id)},verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(model==id,{vm.setAiModel(id)})
                    Text(name)
                }
            }
        }
        item {Destination("مدیریت کلیدها","اتصال و تست سرویس‌ها",Icons.Default.Key){vm.navigateToSubScreen(SubScreen.ApiManager)}}
        item {Destination("حافظه","مشاهده، افزودن و حذف ترجیحات",Icons.Default.Psychology){vm.navigateToSubScreen(SubScreen.MemoryManager)}}
        item {Destination("مجوزهای گوشی","پیامک، مخاطب و اعلان",Icons.Default.Security){vm.navigateToSubScreen(SubScreen.SetupWizard)}}
        item {Destination("قوانین","مخاطبان و پاسخ خودکار",Icons.Default.Rule){open("قوانین")}}
        item {Destination("وضعیت سیستم","آمار، تحلیل و پیام‌های در صف",Icons.Default.Insights){open("وضعیت سیستم")}}
        item {Destination("گزارش فعالیت","خطاها و زمان پاسخ",Icons.Default.History){vm.navigateToSubScreen(SubScreen.ActivityLogs)}}
        item {Destination("تنظیمات پیشرفته","شخصیت، سیم‌کارت و زمان پاسخ",Icons.Default.Settings){open("تنظیمات پیشرفته")}}
    }
}
