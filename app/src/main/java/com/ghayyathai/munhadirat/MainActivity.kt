package com.ghayyathai.munhadirat

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val Cream = Color(0xFFFFF8E7)
private val DeepGreen = Color(0xFF234638)
private val Copper = Color(0xFFB47A4C)
private val Ink = Color(0xFF382820)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(35, 70, 56)
        window.navigationBarColor = android.graphics.Color.rgb(35, 70, 56)
        window.decorView.systemUiVisibility = 0

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = DeepGreen,
                    secondary = Copper,
                    background = Cream,
                    surface = Cream,
                    onBackground = Ink,
                    onSurface = Ink
                )
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl
                ) {
                    ReaderScreen()
                }
            }
        }
    }
}

private data class RenderedPage(
    val bitmap: Bitmap,
    val count: Int
)

private fun renderPdfPage(
    context: android.content.Context,
    pageIndex: Int
): RenderedPage {
    val file = File(context.cacheDir, "munhadirat_book.pdf")
    if (!file.exists() || file.length() == 0L) {
        context.assets.open("book.pdf").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
    }

    val descriptor = ParcelFileDescriptor.open(
        file, ParcelFileDescriptor.MODE_READ_ONLY
    )

    descriptor.use { fd ->
        PdfRenderer(fd).use { renderer ->
            val index = pageIndex.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(index).use { page ->
                val scale = minOf(1.5f, 1400f / page.width.toFloat())
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(
                    width, height, Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(
                    bitmap, null, null,
                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                )
                return RenderedPage(bitmap, renderer.pageCount)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderScreen() {
    val context = LocalContext.current
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(351) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pageIndex) {
        loading = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                renderPdfPage(context, pageIndex)
            }
            bitmap = result.bitmap
            pageCount = result.count
        } catch (e: Exception) {
            error = "تعذر عرض الصفحة. ${e.localizedMessage ?: ""}"
        }
        loading = false
    }

    Scaffold(
        containerColor = Cream,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "منحدرات خطيرة",
                            color = Cream,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            "في طريق الدعوة",
                            color = Cream.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeepGreen
                )
            )
        },
        bottomBar = {
            Surface(color = DeepGreen, shadowElevation = 8.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "الصفحة ${pageIndex + 1} من $pageCount",
                        color = Cream,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Copper,
                                contentColor = Color.White
                            )
                        ) {
                            Text("الصفحة التالية")
                        }
                        Button(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Cream,
                                contentColor = DeepGreen
                            )
                        ) {
                            Text("الصفحة السابقة")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "إعداد وتطوير: محمد عبد الرحمن غياث",
                        color = Cream.copy(alpha = 0.75f),
                        fontSize = 11.sp
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loading && bitmap == null -> CircularProgressIndicator(
                            color = DeepGreen
                        )
                        error != null -> Text(
                            error!!,
                            color = Ink,
                            textAlign = TextAlign.Center
                        )
                        bitmap != null -> Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = "صفحة من الكتاب",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    if (loading && bitmap != null) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = DeepGreen
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "مطالعة الكتاب",
                color = DeepGreen,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
    }
}
