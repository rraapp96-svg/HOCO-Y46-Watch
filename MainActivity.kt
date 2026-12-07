package com.hoco.y46faces

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private val Cyan = Color(0xFF35C8D6)
private val Navy = Color(0xFF101820)
private val Muted = Color(0xFF9BA8B2)

data class Face(val id: Int, val title: String, val category: String, val style: Int)

class MainActivity : ComponentActivity() {
    private var scanCallback: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private val found = mutableStateListOf<BluetoothDevice>()
    private val status = mutableStateOf("غير متصل")
    private val serviceText = mutableStateOf("لم يتم فحص خدمات الساعة بعد")
    private val selectedFace = mutableIntStateOf(1)

    private val permissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.all { it }) startScan()
            else status.value = "يرجى السماح بصلاحيات Bluetooth"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, background = Navy, surface = Color(0xFF1B2730),
                onBackground = Color.White, onSurface = Color.White
            )) {
                WatchFacesApp(
                    found = found,
                    status = status.value,
                    serviceText = serviceText.value,
                    selected = selectedFace.intValue,
                    onScan = { requestPermissionsAndScan() },
                    onConnect = { device -> connect(device) },
                    onSelect = { selectedFace.intValue = it }
                )
            }
        }
    }

    private fun requestPermissionsAndScan() {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startScan() else permissionsLauncher.launch(missing.toTypedArray())
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            status.value = "فعّل Bluetooth في الهاتف أولاً"
            return
        }
        found.clear()
        status.value = "جارٍ البحث عن الساعة..."
        val scanner = adapter.bluetoothLeScanner ?: run {
            status.value = "تعذر بدء فحص Bluetooth"
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device.name ?: result.scanRecord?.deviceName ?: ""
                if (name.contains("HOCO", true) || name.contains("Y46", true)) {
                    if (found.none { it.address == result.device.address }) found.add(result.device)
                }
            }
            override fun onScanFailed(errorCode: Int) {
                status.value = "فشل البحث: $errorCode"
            }
        }
        scanCallback = callback
        scanner.startScan(callback)
        window.decorView.postDelayed({
            try { scanner.stopScan(callback) } catch (_: Exception) {}
            if (found.isEmpty()) status.value = "لم نعثر على HOCO Y46؛ قرّب الساعة وحاول مجدداً"
            else status.value = "تم العثور على ${found.size} جهاز"
        }, 12000)
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        try {
            gatt?.close()
            status.value = "جارٍ الاتصال بـ ${device.name ?: "HOCO Y46"}..."
            gatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
                    runOnUiThread {
                        if (newState == BluetoothProfile.STATE_CONNECTED) {
                            status.value = "متصل بالساعة؛ جارٍ فحص الخدمات"
                            g.discoverServices()
                        } else {
                            status.value = "انقطع الاتصال"
                            serviceText.value = "لا توجد خدمات مقروءة"
                        }
                    }
                }
                override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                    val summary = g.services.joinToString("\n") { service ->
                        val chars = service.characteristics.joinToString(", ") { it.uuid.toString().take(8) }
                        "${service.uuid}  [$chars]"
                    }
                    runOnUiThread {
                        serviceText.value = if (summary.isBlank()) "لم تُكتشف خدمات" else summary
                        status.value = "اتصال ناجح؛ تم فحص خدمات Bluetooth"
                    }
                }
            }, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            status.value = "تعذر الاتصال: ${e.message ?: "خطأ غير معروف"}"
        }
    }

    override fun onDestroy() {
        try { gatt?.disconnect(); gatt?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}

@Composable
private fun WatchFacesApp(
    found: List<BluetoothDevice>, status: String, serviceText: String, selected: Int,
    onScan: () -> Unit, onConnect: (BluetoothDevice) -> Unit, onSelect: (Int) -> Unit
) {
    val faces = listOf(
        Face(1, "ليلي كلاسيكي", "كلاسيكية", 0),
        Face(2, "أزرق رقمي", "رقمية", 1),
        Face(3, "كرونو فاخر", "فاخرة", 2),
        Face(4, "رياضي", "رياضية", 3),
        Face(5, "أبيض بسيط", "كلاسيكية", 4),
        Face(6, "سايبر", "رقمية", 5)
    )
    var category by remember { mutableStateOf("الكل") }
    val categories = listOf("الكل", "كلاسيكية", "رقمية", "رياضية", "فاخرة")
    val filtered = faces.filter { category == "الكل" || it.category == category }

    Scaffold(containerColor = Navy, topBar = {
        TopAppBarCompat()
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("مكتبة واجهات HOCO Y46", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("اختر واجهة لمعاينتها", color = Muted, fontSize = 13.sp)
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B2730))) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = Cyan)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("اتصال الساعة", fontWeight = FontWeight.Bold)
                                Text(status, color = Muted, fontSize = 12.sp)
                            }
                            Button(onClick = onScan) { Text("بحث") }
                        }
                        found.forEach { device ->
                            Row(Modifier.fillMaxWidth().clickable { onConnect(device) }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(device.name ?: "HOCO Y46", Modifier.weight(1f))
                                Text("اتصال", color = Cyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item {
                Text("التصنيفات", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    categories.forEach { item ->
                        FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) })
                    }
                }
            }
            items(filtered) { face ->
                FaceCard(face = face, selected = selected == face.id, onClick = { onSelect(face.id) })
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF26333C))) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("الإرسال إلى الساعة", fontWeight = FontWeight.Bold)
                        Text("معاينة الواجهات تعمل. إرسالها إلى الساعة غير مفعّل بعد، لأن بروتوكول ملفات الواجهات وأوامر النقل الخاصة بـ Y46 لم يتم التحقق منها.", color = Muted, fontSize = 12.sp)
                        Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                            Text("سيُفعّل بعد التحقق من بروتوكول الساعة")
                        }
                    }
                }
            }
            item {
                Text("معلومات فنية", fontWeight = FontWeight.Bold)
                Text("الخدمات المكتشفة من جهازك:\n$serviceText", color = Muted, fontSize = 10.sp)
            }
            item {
                Text("الإصدار 0.1.0 • نموذج أولي", color = Muted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun TopAppBarCompat() {
    Surface(color = Navy) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Watch, contentDescription = null, tint = Cyan, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Text("HOCO Y46 Watch Faces", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

@Composable
private fun FaceCard(face: Face, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .then(if (selected) Modifier.border(2.dp, Cyan, RoundedCornerShape(18.dp)) else Modifier),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B2730))
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                FacePreview(face.style, Modifier.size(108.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(face.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(face.category, color = Muted, fontSize = 12.sp)
                if (selected) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Cyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("تم اختيارها للمعاينة", color = Cyan, fontSize = 11.sp)
                    }
                } else {
                    Text("اضغط للمعاينة", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun FacePreview(style: Int, modifier: Modifier = Modifier) {
    val bg = when (style) {
        1 -> Color(0xFF061B2B)
        2 -> Color(0xFF080B10)
        3 -> Color(0xFF101B20)
        4 -> Color(0xFFF1F2EE)
        else -> Color(0xFF050608)
    }
    val fg = if (style == 4) Color(0xFF18252D) else Color.White
    Box(modifier.background(bg, CircleShape).border(2.dp, Color(0xFF667680), CircleShape),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(9.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = size.minDimension * .43f
            if (style == 1 || style == 5) {
                drawCircle(Cyan, radius = r, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0 - 90.0)
                    val inner = r * .86f
                    val outer = r * .98f
                    drawLine(Cyan, Offset(c.x + inner * kotlin.math.cos(a).toFloat(), c.y + inner * kotlin.math.sin(a).toFloat()),
                        Offset(c.x + outer * kotlin.math.cos(a).toFloat(), c.y + outer * kotlin.math.sin(a).toFloat()), 2.dp.toPx())
                }
                drawLine(fg, c, Offset(c.x - r * .1f, c.y - r * .55f), 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(fg, c, Offset(c.x + r * .55f, c.y - r * .15f), 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(Color.Red, c, Offset(c.x + r * .1f, c.y + r * .75f), 1.dp.toPx())
                drawCircle(Cyan, 3.dp.toPx(), c)
            } else {
                drawCircle(Cyan.copy(alpha = .8f), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                drawLine(Cyan, Offset(c.x, c.y-r), Offset(c.x, c.y-r*.82f), 2.dp.toPx())
                drawLine(Cyan, Offset(c.x+r, c.y), Offset(c.x+r*.82f, c.y), 2.dp.toPx())
                drawLine(Cyan, Offset(c.x, c.y+r), Offset(c.x, c.y+r*.82f), 2.dp.toPx())
                drawLine(Cyan, Offset(c.x-r, c.y), Offset(c.x-r*.82f, c.y), 2.dp.toPx())
            }
        }
        if (style == 1 || style == 3 || style == 5) {
            Text(if (style == 3) "10:08" else "10:08", color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        if (style == 4) Text("10:08", color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
