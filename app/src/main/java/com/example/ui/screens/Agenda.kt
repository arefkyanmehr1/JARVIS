package com.example.ui.screens

import android.Manifest
import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.example.JarvisApplication
import com.example.reminder.*
import java.util.*
import java.text.SimpleDateFormat

@Composable
internal fun Agenda(app:JarvisApplication) {
    val c=LocalContext.current
    var note by rememberSaveable {mutableStateOf("")}
    var due by rememberSaveable {mutableLongStateOf(Calendar.getInstance().apply {
        add(Calendar.DATE,1);set(Calendar.HOUR_OF_DAY,9);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
    }.timeInMillis)}
    var speak by rememberSaveable { mutableStateOf(true) }
    var cloud by rememberSaveable { mutableStateOf(false) }
    var feedback by remember {mutableStateOf("")}
    val version by Reminders.changed.collectAsState()
    val entries=remember(version){Reminders.list(app)}
    var exact by remember {mutableStateOf(Reminders.precise(app))}
    val special=rememberLauncherForActivityResult(StartActivityForResult()) {exact=Reminders.precise(app);Reminders.restore(app)}
    val stamp=remember {SimpleDateFormat("EEEE d MMMM yyyy  •  HH:mm",Locale.forLanguageTag("fa-IR"))}
    fun save() {
        if(due<=System.currentTimeMillis()) { feedback="زمان انتخاب‌شده گذشته است";return }
        if(!app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            feedback="اعلان‌های جارویس را در تنظیمات گوشی روشن کن";return
        }
        runCatching {
            Reminders.add(app,due,note,speak,cloud && speak)
            feedback="ثبت شد • "+stamp.format(Date(due))
            note=""
        }.onFailure { feedback="یادآور ثبت نشد. دسترسی اعلان و زمان را بررسی کن" }
    }
    val ask=rememberLauncherForActivityResult(RequestPermission()) { if(it) save() else feedback="اجازهٔ نمایش اعلان لازم است" }
    val palette=MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp,8.dp,16.dp,32.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            Surface(color=palette.surface,shape=RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("چی رو یادت بندازم؟",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.ExtraBold)
                    OutlinedTextField(note,{
                        note=it.take(350)
                        parseReminder(note,due)?.let {value->due=value}
                    },Modifier.fillMaxWidth(),minLines=2,maxLines=5,
                        placeholder={Text("فردا ساعت ۵ عصر به علی زنگ بزن")})
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        OutlinedButton({
                            val cal=Calendar.getInstance().apply {timeInMillis=due}
                            DatePickerDialog(c,{_,y,m,d->cal.set(y,m,d);due=cal.timeInMillis},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DATE)).show()
                        },Modifier.weight(1f)) {Text("انتخاب روز")}
                        OutlinedButton({
                            val cal=Calendar.getInstance().apply {timeInMillis=due}
                            TimePickerDialog(c,{_,h,m->cal.set(Calendar.HOUR_OF_DAY,h);cal.set(Calendar.MINUTE,m);due=cal.timeInMillis},cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE),true).show()
                        },Modifier.weight(1f)) {Text("انتخاب ساعت")}
                    }
                    Text(stamp.format(Date(due)),color=palette.secondary,fontWeight=FontWeight.Bold)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("خواندن با صدا، حتی با قفل بسته",Modifier.weight(1f),fontSize=14.sp)
                        Switch(speak,{speak=it})
                    }
                    if(speak) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(cloud,{cloud=it})
                            Text("آماده‌سازی صدا با Gemini",fontWeight=FontWeight.Bold)
                        }
                        Text(if(cloud)"نام و متن برای ساخت صدا به گوگل فرستاده می‌شود. فایل روی گوشی می‌ماند تا پخش شود."
                            else "برای خواندن محلی، صدای آفلاین فارسی روی گوشی لازم است.",style=MaterialTheme.typography.bodySmall)
                    }
                    if(!exact && Build.VERSION.SDK_INT>=31) {
                        Text("بدون مجوز زمان دقیق، اعلان ممکن است دیر برسد و پخش صدا محدود شود.",color=palette.error)
                        TextButton({runCatching {special.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+app.packageName)))}.onFailure { feedback="در تنظیمات، دسترسی زنگ و یادآوری را فعال کن" }}) {Text("فعال‌کردن زمان دقیق")}
                    }
                    Button({if(Build.VERSION.SDK_INT>=33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else save()},
                        Modifier.fillMaxWidth(),enabled=note.isNotBlank()) {Text("ثبت یادآور")}
                    if(feedback.isNotBlank()) Text(feedback,color=palette.onSurfaceVariant)
                }
            }
        }
        item {Text("برنامهٔ من",style=MaterialTheme.typography.titleLarge)}
        items(entries.sortedBy {it.fired},key={it.id}) {r->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text,fontWeight=FontWeight.Bold)
                        Text(stamp.format(Date(r.due)),style=MaterialTheme.typography.bodySmall)
                        Text(when {
                            r.fired->"زمان گذشته"
                            !r.speak->"اعلان"
                            Reminders.file(app,r.id).exists()->"صدا آماده است"
                            else->"اعلان و صدا"
                        },color=palette.primary,style=MaterialTheme.typography.labelMedium)
                    }
                    IconButton({Reminders.delete(app,r.id)}){Icon(Icons.Default.Delete,"حذف یادآور")}
                }
            }
        }
    }
}
