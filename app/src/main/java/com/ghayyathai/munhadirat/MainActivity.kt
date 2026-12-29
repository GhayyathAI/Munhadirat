package com.ghayyathai.munhadirat

import android.content.*
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val Cream = Color(0xFFFFF8E7)
private val Green = Color(0xFF234638)
private val Copper = Color(0xFFB47A4C)
private val Ink = Color(0xFF382820)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(35,70,56)
        window.navigationBarColor = android.graphics.Color.rgb(35,70,56)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary=Green, secondary=Copper, background=Cream,
                surface=Cream, onSurface=Ink, onBackground=Ink
            )) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MunhadiratApp { enabled ->
                        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        }
    }
}

private data class PageImage(val bitmap: Bitmap, val count: Int)

private fun renderPage(context: Context, number: Int): PageImage {
    val file = File(context.cacheDir, "munhadirat_book.pdf")
    if (!file.exists() || file.length()==0L) {
        context.assets.open("book.pdf").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
    }
    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    fd.use {
        PdfRenderer(it).use { renderer ->
            renderer.openPage(number.coerceIn(0,renderer.pageCount-1)).use { page ->
                val scale = minOf(1.6f,1500f/page.width.toFloat())
                val bitmap = Bitmap.createBitmap(
                    (page.width*scale).toInt().coerceAtLeast(1),
                    (page.height*scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return PageImage(bitmap,renderer.pageCount)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MunhadiratApp(keepScreen: (Boolean)->Unit) {
    val context= LocalContext.current
    val prefs= remember { context.getSharedPreferences("reader",Context.MODE_PRIVATE) }

    var entered by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(prefs.getInt("last",0)) }
    var count by remember { mutableIntStateOf(351) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var settings by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var jump by remember { mutableStateOf(false) }
    var pageText by remember { mutableStateOf("") }
    var screenOn by remember { mutableStateOf(false) }

    val bookmarks=remember {
        mutableStateListOf<Int>().also {
            it.addAll(prefs.getStringSet("marks",emptySet()).orEmpty().mapNotNull(String::toIntOrNull))
        }
    }
    val favorites=remember {
        mutableStateListOf<Int>().also {
            it.addAll(prefs.getStringSet("favs",emptySet()).orEmpty().mapNotNull(String::toIntOrNull))
        }
    }

    fun go(n:Int) {
        page=n.coerceIn(0,count-1)
        prefs.edit().putInt("last",page).apply()
    }
    fun persist(key:String,list:List<Int>) {
        prefs.edit().putStringSet(key,list.map(Int::toString).toSet()).apply()
    }
    fun copyReference() {
        val text="منحدرات خطيرة في طريق الدعوة — الصفحة ${page+1}"
        val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("مرجع الصفحة",text))
        android.widget.Toast.makeText(context,"تم نسخ مرجع الصفحة",android.widget.Toast.LENGTH_SHORT).show()
    }
    fun shareReference() {
        val text="منحدرات خطيرة في طريق الدعوة\nالصفحة: ${page+1}\nإعداد وتطوير: محمد عبد الرحمن غياث"
        val intent=Intent(Intent.ACTION_SEND).apply {
            type="text/plain"
            putExtra(Intent.EXTRA_SUBJECT,"منحدرات خطيرة في طريق الدعوة")
            putExtra(Intent.EXTRA_TEXT,text)
        }
        context.startActivity(Intent.createChooser(intent,"مشاركة مرجع الصفحة"))
    }

    LaunchedEffect(entered,page) {
        if (entered) {
            loading=true
            error=null
            try {
                val result=withContext(Dispatchers.IO) { renderPage(context,page) }
                bitmap=result.bitmap
                count=result.count
                prefs.edit().putInt("last",page).apply()
            } catch(e:Exception) {
                error="تعذر عرض الصفحة: ${e.localizedMessage ?: "خطأ غير معروف"}"
            }
            loading=false
        }
    }

    if (!entered) {
        Scaffold(containerColor=Cream) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(26.dp),
                horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.Center
            ) {
                Surface(shape=RoundedCornerShape(26.dp),color=Color.White,shadowElevation=8.dp) {
                    Image(
                        painter=androidx.compose.ui.res.painterResource(R.drawable.app_icon),
                        contentDescription="أيقونة الكتاب",
                        modifier=Modifier.size(175.dp).padding(10.dp),
                        contentScale=ContentScale.Fit
                    )
                }
                Spacer(Modifier.height(28.dp))
                Text("منحدرات خطيرة",fontSize=28.sp,fontWeight=FontWeight.Bold,color=Green)
                Text("في طريق الدعوة",fontSize=20.sp,color=Ink)
                Spacer(Modifier.height(12.dp))
                Text("مطالعة الكتاب بصفحاته الأصلية",color=Ink.copy(alpha=.7f))
                Spacer(Modifier.height(30.dp))
                Button(
                    onClick={entered=true},
                    modifier=Modifier.fillMaxWidth().height(58.dp),
                    shape=RoundedCornerShape(17.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=Green)
                ) { Text("ابدأ قراءة الكتاب",fontSize=18.sp) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick={entered=true;go(0)},modifier=Modifier.fillMaxWidth()) {
                    Text("البدء من الغلاف")
                }
                Spacer(Modifier.height(25.dp))
                Text("إعداد وتطوير: محمد عبد الرحمن غياث",color=Copper,fontSize=12.sp)
            }
        }
    } else {
        Scaffold(
            containerColor=Cream,
            topBar={
                TopAppBar(
                    title={
                        Column {
                            Text("منحدرات خطيرة",color=Cream,fontWeight=FontWeight.Bold)
                            Text("في طريق الدعوة",color=Cream.copy(alpha=.8f),fontSize=11.sp)
                        }
                    },
                    actions={
                        TextButton(onClick={copyReference()}) { Text("نسخ",color=Cream) }
                        TextButton(onClick={shareReference()}) { Text("مشاركة",color=Cream) }
                        TextButton(onClick={settings=true}) { Text("إعدادات",color=Cream) }
                    },
                    colors=TopAppBarDefaults.topAppBarColors(containerColor=Green)
                )
            },
            bottomBar={
                Surface(color=Green,shadowElevation=8.dp) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp),
                        horizontalAlignment=Alignment.CenterHorizontally
                    ) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                            AssistChip(onClick={go(0)},label={Text("الغلاف")})
                            AssistChip(onClick={go(4)},label={Text("المقدمة")})
                            AssistChip(onClick={go(5)},label={Text("مقدمة المؤلف")})
                            AssistChip(onClick={jump=true},label={Text("انتقال")})
                        }
                        Text("الصفحة ${page+1} من $count",color=Cream,fontSize=13.sp)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick={go(page+1)},enabled=page<count-1,
                                modifier=Modifier.weight(1f),
                                colors=ButtonDefaults.buttonColors(containerColor=Copper)
                            ) { Text("الصفحة التالية") }
                            OutlinedButton(
                                onClick={go(page-1)},enabled=page>0,
                                modifier=Modifier.weight(1f),
                                colors=ButtonDefaults.outlinedButtonColors(contentColor=Cream)
                            ) { Text("الصفحة السابقة") }
                        }
                        Text("إعداد وتطوير: محمد عبد الرحمن غياث",color=Cream.copy(alpha=.7f),fontSize=10.sp)
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(9.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick={
                            if(page in bookmarks) bookmarks.remove(page) else bookmarks.add(page)
                            persist("marks",bookmarks)
                        },modifier=Modifier.weight(1f)
                    ) { Text(if(page in bookmarks) "إزالة العلامة" else "علامة مرجعية") }
                    OutlinedButton(
                        onClick={
                            if(page in favorites) favorites.remove(page) else favorites.add(page)
                            persist("favs",favorites)
                        },modifier=Modifier.weight(1f)
                    ) { Text(if(page in favorites) "إزالة المفضلة" else "المفضلة") }
                    OutlinedButton(onClick={saved=true}) { Text("المحفوظات") }
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    color=Color.White,shape=RoundedCornerShape(13.dp),
                    shadowElevation=3.dp,modifier=Modifier.fillMaxWidth().weight(1f)
                ) {
                    Box(
                        Modifier.fillMaxSize().padding(6.dp).pointerInput(page,count) {
                            var distance=0f
                            detectHorizontalDragGestures(
                                onHorizontalDrag={change,amount ->
                                    distance+=amount
                                    change.consume()
                                },
                                onDragEnd={
                                    if(distance < -75f && page<count-1) go(page+1)
                                    if(distance > 75f && page>0) go(page-1)
                                    distance=0f
                                }
                            )
                        },
                        contentAlignment=Alignment.Center
                    ) {
                        when {
                            loading && bitmap==null -> CircularProgressIndicator(color=Green)
                            error!=null -> Text(error ?: "",color=Ink,textAlign=TextAlign.Center)
                            bitmap!=null -> Image(
                                bitmap=bitmap!!.asImageBitmap(),
                                contentDescription="صفحة من الكتاب",
                                modifier=Modifier.fillMaxSize(),
                                contentScale=ContentScale.Fit
                            )
                        }
                        if(loading && bitmap!=null) CircularProgressIndicator(color=Green)
                    }
                }
                Text("اسحب أفقيًا للتنقل بين الصفحات",Modifier.fillMaxWidth().padding(5.dp),color=Ink.copy(alpha=.65f),textAlign=TextAlign.Center,fontSize=11.sp)
            }
        }
    }

    if(settings) AlertDialog(
        onDismissRequest={settings=false},
        title={Text("إعدادات المطالعة")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("إبقاء الشاشة مضاءة",Modifier.weight(1f))
                    Switch(checked=screenOn,onCheckedChange={
                        screenOn=it
                        keepScreen(it)
                    })
                }
                Text("يُحفظ موضع القراءة تلقائيًا.")
                Text("النسخ ينسخ مرجع الصفحة، والمشاركة ترسل عنوان الكتاب ورقم الصفحة. نص صفحات PDF المصوّرة غير قابل للتحديد حاليًا.")
            }
        },
        confirmButton={TextButton(onClick={settings=false}) { Text("تم") }}
    )

    if(jump) AlertDialog(
        onDismissRequest={jump=false},
        title={Text("الانتقال إلى صفحة")},
        text={
            OutlinedTextField(
                value=pageText,
                onValueChange={pageText=it.filter(Char::isDigit).take(4)},
                label={Text("رقم الصفحة من 1 إلى $count")},
                singleLine=true
            )
        },
        confirmButton={
            TextButton(onClick={
                pageText.toIntOrNull()?.let { go(it-1) }
                pageText=""
                jump=false
            }) { Text("انتقال") }
        },
        dismissButton={TextButton(onClick={jump=false}) { Text("إلغاء") }}
    )

    if(saved) AlertDialog(
        onDismissRequest={saved=false},
        title={Text("العلامات والمفضلة")},
        text={
            LazyColumn(Modifier.heightIn(max=360.dp)) {
                item { Text("العلامات المرجعية",fontWeight=FontWeight.Bold,color=Green) }
                items(bookmarks.toList()) { p ->
                    Text("الصفحة ${p+1}",Modifier.fillMaxWidth().clickable { go(p);saved=false }.padding(10.dp))
                }
                item { HorizontalDivider(); Text("المفضلة",fontWeight=FontWeight.Bold,color=Green) }
                items(favorites.toList()) { p ->
                    Text("الصفحة ${p+1}",Modifier.fillMaxWidth().clickable { go(p);saved=false }.padding(10.dp))
                }
                if(bookmarks.isEmpty() && favorites.isEmpty()) item { Text("لا توجد صفحات محفوظة بعد.") }
            }
        },
        confirmButton={TextButton(onClick={saved=false}) { Text("إغلاق") }}
    )
}
