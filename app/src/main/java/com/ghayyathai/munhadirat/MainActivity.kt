package com.ghayyathai.munhadirat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val PageCream = Color(0xFFF7F1E5)
private val PagePaper = Color(0xFFFFFDF7)
private val PageGreen = Color(0xFF244638)
private val PageGreenLight = Color(0xFFE7EEE8)
private val PageCopper = Color(0xFFB66D3D)
private val PageCopperLight = Color(0xFFF4E6D9)
private val PageInk = Color(0xFF30291F)
private val PageMuted = Color(0xFF81796D)

private data class BookSection(
    val title: String,
    val subtitle: String,
    val printedPage: Int,
    val marker: String
) {
    val pdfIndex: Int get() = printedPage - 1
}

private val bookSections = listOf(
    BookSection("التقديم", "تقديم العلامة عبد المجيد الريمي", 5, "١"),
    BookSection("مقدمة المؤلف", "مدخل المؤلف إلى موضوع الكتاب", 6, "٢"),
    BookSection("التعريف بالديمقراطية", "القسم الأول من موضوع الكتاب", 11, "٣"),
    BookSection("الديمقراطية بين ظلمات المعاني وشؤم المقاصد وخداع الشعارات", "القسم الثاني", 91, "٤"),
    BookSection("الديمقراطية ودعاوى التمرية والتوفيق والتلفيق", "القسم الثالث", 115, "٥"),
    BookSection("دعاة الديمقراطية والعلمانية", "القسم الرابع", 133, "٦")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(36, 70, 56)
        window.navigationBarColor = android.graphics.Color.rgb(36, 70, 56)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = PageGreen, secondary = PageCopper, background = PageCream,
                surface = PagePaper, onSurface = PageInk, onBackground = PageInk
            )) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MunhadiratBookApp { enabled ->
                        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        }
    }
}

private data class RenderedBookPage(val bitmap: Bitmap, val pageCount: Int)

private fun renderBookPage(context: Context, pageIndex: Int): RenderedBookPage {
    val pdfFile = File(context.cacheDir, "munhadirat_original_book.pdf")
    if (!pdfFile.exists() || pdfFile.length() == 0L) {
        context.assets.open("book.pdf").use { input ->
            pdfFile.outputStream().use { output -> input.copyTo(output) }
        }
    }
    val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
    descriptor.use { fd ->
        PdfRenderer(fd).use { renderer ->
            val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(safeIndex).use { page ->
                val scale = minOf(1.7f, 1600f / page.width.toFloat())
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return RenderedBookPage(bitmap, renderer.pageCount)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MunhadiratBookApp(onKeepScreenOn: (Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("munhadirat_reader_v2", Context.MODE_PRIVATE) }
    var screen by remember { mutableStateOf("welcome") }
    var currentPage by remember { mutableIntStateOf(prefs.getInt("last_page", 0)) }
    var pageCount by remember { mutableIntStateOf(351) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showPageJump by remember { mutableStateOf(false) }
    var pageInput by remember { mutableStateOf("") }
    var keepScreenOn by remember { mutableStateOf(false) }

    val bookmarks = remember {
        mutableStateListOf<Int>().also { list ->
            list.addAll(prefs.getStringSet("bookmarks", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.distinct().sorted())
        }
    }
    val favorites = remember {
        mutableStateListOf<Int>().also { list ->
            list.addAll(prefs.getStringSet("favorites", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.distinct().sorted())
        }
    }

    fun goToPage(index: Int) {
        currentPage = index.coerceIn(0, pageCount - 1)
        prefs.edit().putInt("last_page", currentPage).apply()
    }
    fun savePageList(key: String, pages: List<Int>) {
        prefs.edit().putStringSet(key, pages.map { it.toString() }.toSet()).apply()
    }
    fun copyReference() {
        val text = "منحدرات خطيرة في طريق الدعوة — الصفحة ${currentPage + 1}"
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("مرجع الصفحة", text))
        android.widget.Toast.makeText(context, "تم نسخ مرجع الصفحة", android.widget.Toast.LENGTH_SHORT).show()
    }
    fun shareReference() {
        val text = "منحدرات خطيرة في طريق الدعوة\nالصفحة: ${currentPage + 1}\nإعداد وتطوير: محمد عبد الرحمن غياث"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "منحدرات خطيرة في طريق الدعوة")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(sendIntent, "مشاركة مرجع الصفحة"))
    }

    LaunchedEffect(screen, currentPage) {
        if (screen == "reader") {
            isLoading = true
            loadError = null
            try {
                val rendered = withContext(Dispatchers.IO) { renderBookPage(context, currentPage) }
                pageBitmap = rendered.bitmap
                pageCount = rendered.pageCount
                prefs.edit().putInt("last_page", currentPage).apply()
            } catch (exception: Exception) {
                loadError = "تعذر فتح الصفحة. ${exception.localizedMessage ?: "يرجى المحاولة مجددًا"}"
            }
            isLoading = false
        }
    }

    when (screen) {
        "welcome" -> WelcomeScreen(
            onStart = { screen = "sections" },
            onContinue = {
                goToPage(prefs.getInt("last_page", 0))
                screen = "reader"
            }
        )
        "sections" -> SectionsScreen(
            onBack = { screen = "welcome" },
            onContinue = {
                goToPage(prefs.getInt("last_page", 0))
                screen = "reader"
            },
            onSection = { section ->
                goToPage(section.pdfIndex)
                screen = "reader"
            }
        )
        else -> Scaffold(
            containerColor = PageCream,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("منحدرات خطيرة", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("في طريق الدعوة", color = Color.White.copy(alpha = .78f), fontSize = 11.sp)
                        }
                    },
                    navigationIcon = {
                        TextButton(onClick = { screen = "sections" }) { Text("الأقسام", color = Color.White) }
                    },
                    actions = {
                        TextButton(onClick = { copyReference() }) { Text("نسخ", color = Color.White) }
                        TextButton(onClick = { shareReference() }) { Text("مشاركة", color = Color.White) }
                        TextButton(onClick = { showSettings = true }) { Text("الإعدادات", color = Color.White) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PageGreen)
                )
            },
            bottomBar = {
                ReaderControls(
                    page = currentPage, count = pageCount,
                    onPrevious = { goToPage(currentPage - 1) },
                    onNext = { goToPage(currentPage + 1) },
                    onJump = { showPageJump = true }
                )
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionTile(
                        title = if (currentPage in bookmarks) "إزالة العلامة" else "حفظ علامة",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (currentPage in bookmarks) bookmarks.remove(currentPage) else bookmarks.add(currentPage)
                            savePageList("bookmarks", bookmarks)
                        }
                    )
                    ActionTile(
                        title = if (currentPage in favorites) "إزالة المفضلة" else "إضافة للمفضلة",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (currentPage in favorites) favorites.remove(currentPage) else favorites.add(currentPage)
                            savePageList("favorites", favorites)
                        }
                    )
                    ActionTile("المحفوظات", Modifier.weight(1f)) { showBookmarks = true }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    Modifier.fillMaxWidth().weight(1f),
                    color = PagePaper, shape = RoundedCornerShape(18.dp), shadowElevation = 4.dp
                ) {
                    Box(
                        Modifier.fillMaxSize().padding(9.dp).pointerInput(currentPage, pageCount) {
                            var dragDistance = 0f
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, amount -> dragDistance += amount; change.consume() },
                                onDragEnd = {
                                    if (dragDistance < -65f && currentPage < pageCount - 1) goToPage(currentPage + 1)
                                    else if (dragDistance > 65f && currentPage > 0) goToPage(currentPage - 1)
                                    dragDistance = 0f
                                }
                            )
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isLoading && pageBitmap == null -> CircularProgressIndicator(color = PageCopper)
                            loadError != null -> Text(loadError ?: "", color = PageInk, textAlign = TextAlign.Center)
                            pageBitmap != null -> Image(
                                pageBitmap!!.asImageBitmap(),
                                contentDescription = "صفحة الكتاب رقم ${currentPage + 1}",
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                        }
                        if (isLoading && pageBitmap != null) CircularProgressIndicator(color = PageCopper)
                    }
                }
                Text(
                    "اسحب الصفحة يمينًا أو يسارًا للتنقل",
                    Modifier.fillMaxWidth().padding(top = 7.dp),
                    color = PageMuted, fontSize = 11.sp, textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false },
        title = { Text("إعدادات المطالعة", color = PageGreen, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("إبقاء الشاشة مضاءة أثناء القراءة", Modifier.weight(1f))
                    Switch(keepScreenOn, onCheckedChange = {
                        keepScreenOn = it
                        onKeepScreenOn(it)
                    })
                }
                Text("يُحفظ موضع القراءة والعلامات المرجعية على جهازك.")
                Text("النسخ والمشاركة حاليًا لمرجع الصفحة. صفحات الكتاب الأصلية محفوظة كما هي.")
            }
        },
        confirmButton = { TextButton(onClick = { showSettings = false }) { Text("تم", color = PageCopper) } }
    )

    if (showPageJump) AlertDialog(
        onDismissRequest = { showPageJump = false },
        title = { Text("الانتقال إلى صفحة") },
        text = {
            OutlinedTextField(
                value = pageInput,
                onValueChange = { pageInput = it.filter(Char::isDigit).take(4) },
                label = { Text("رقم الصفحة من 1 إلى $pageCount") },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = {
                pageInput.toIntOrNull()?.let { goToPage(it - 1) }
                pageInput = ""
                showPageJump = false
            }) { Text("انتقال", color = PageCopper) }
        },
        dismissButton = { TextButton(onClick = { showPageJump = false }) { Text("إلغاء") } }
    )

    if (showBookmarks) AlertDialog(
        onDismissRequest = { showBookmarks = false },
        title = { Text("العلامات والمفضلة") },
        text = {
            Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState())) {
                Text("العلامات المرجعية", color = PageGreen, fontWeight = FontWeight.Bold)
                if (bookmarks.isEmpty()) Text("لا توجد علامات محفوظة.")
                bookmarks.sorted().forEach { savedPage ->
                    Text("الصفحة ${savedPage + 1}", Modifier.fillMaxWidth().clickable {
                        goToPage(savedPage); showBookmarks = false
                    }.padding(vertical = 9.dp))
                }
                HorizontalDivider(color = PageCopper.copy(alpha = .35f))
                Text("المفضلة", color = PageGreen, fontWeight = FontWeight.Bold)
                if (favorites.isEmpty()) Text("لا توجد صفحات في المفضلة.")
                favorites.sorted().forEach { savedPage ->
                    Text("الصفحة ${savedPage + 1}", Modifier.fillMaxWidth().clickable {
                        goToPage(savedPage); showBookmarks = false
                    }.padding(vertical = 9.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { showBookmarks = false }) { Text("إغلاق") } }
    )
}

@Composable
private fun WelcomeScreen(onStart: () -> Unit, onContinue: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(PageCream).padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(color = PagePaper, shape = RoundedCornerShape(28.dp), shadowElevation = 9.dp) {
            Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.app_icon),
                contentDescription = "غلاف تطبيق منحدرات خطيرة",
                modifier = Modifier.size(184.dp).padding(12.dp),
                contentScale = ContentScale.Fit
            )
        }
        Spacer(Modifier.height(28.dp))
        Text("منحدرات خطيرة", fontSize = 29.sp, color = PageGreen, fontWeight = FontWeight.Bold)
        Text("في طريق الدعوة", fontSize = 21.sp, color = PageInk)
        Spacer(Modifier.height(12.dp))
        Text("رحلة مطالعة في صفحات الكتاب وأبوابه", color = PageMuted, textAlign = TextAlign.Center, fontSize = 14.sp)
        Spacer(Modifier.height(34.dp))
        Button(
            onClick = onStart, Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PageCopper)
        ) { Text("ابدأ قراءة الكتاب", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onContinue, Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = PageGreen)
        ) { Text("متابعة من حيث وصلت") }
        Spacer(Modifier.height(30.dp))
        Text("إعداد وتطوير: محمد عبد الرحمن غياث", color = PageCopper, fontSize = 12.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionsScreen(onBack: () -> Unit, onContinue: () -> Unit, onSection: (BookSection) -> Unit) {
    Scaffold(
        containerColor = PageCream,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("أبواب الكتاب", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("اختر القسم الذي تريد مطالعته", color = Color.White.copy(alpha = .78f), fontSize = 11.sp)
                    }
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("رجوع", color = Color.White) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageGreen)
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            item {
                Surface(color = PageGreen, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Text("منحدرات خطيرة في طريق الدعوة", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("الديمقراطية أنموذجًا", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onContinue,
                            colors = ButtonDefaults.buttonColors(containerColor = PageCopper),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("متابعة القراءة") }
                    }
                }
            }
            item {
                Text("محتويات الكتاب", color = PageGreen, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 5.dp, bottom = 2.dp))
            }
            items(bookSections) { section -> SectionCard(section) { onSection(section) } }
            item {
                Text(
                    "هذه عناوين الأقسام التي تم التحقق من مواضعها في النسخة الأصلية. ستُستكمل بقية العناوين بعد مراجعة صفحات الكتاب.",
                    color = PageMuted, fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                Text("إعداد وتطوير: محمد عبد الرحمن غياث", color = PageCopper, fontSize = 11.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun SectionCard(section: BookSection, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = PagePaper),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(Modifier.size(46.dp).background(PageGreenLight, CircleShape), contentAlignment = Alignment.Center) {
                Text(section.marker, color = PageGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(section.title, color = PageInk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(section.subtitle, color = PageMuted, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("صفحة", color = PageMuted, fontSize = 10.sp)
                Text(section.printedPage.toString(), color = PageCopper, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ActionTile(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier.height(43.dp).clickable(onClick = onClick), color = PageCopperLight, shape = RoundedCornerShape(11.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Text(title, color = PageGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ReaderControls(page: Int, count: Int, onPrevious: () -> Unit, onNext: () -> Unit, onJump: () -> Unit) {
    Surface(color = PageGreen, shadowElevation = 9.dp) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 13.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("صفحة ${page + 1} من $count", color = Color.White, fontSize = 12.sp)
                TextButton(onClick = onJump) { Text("انتقال إلى صفحة", color = Color.White) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Button(
                    onClick = onPrevious, enabled = page > 0, modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF416A59), contentColor = Color.White)
                ) { Text("السابق") }
                Button(
                    onClick = onNext, enabled = page < count - 1, modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PageCopper, contentColor = Color.White)
                ) { Text("التالي") }
            }
        }
    }
}
