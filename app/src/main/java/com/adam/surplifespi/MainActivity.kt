package com.adam.surplifespi

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.adam.surplifespi.ble.ConnectionStatus
import com.adam.surplifespi.ble.SurplifeBleManager
import com.adam.surplifespi.ble.SurplifeBleProtocol
import com.adam.surplifespi.data.DevicePreferences

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SurplifeTheme {
                SurplifeControllerScreen()
            }
        }
    }
}

@Composable
fun SurplifeTheme(content: @Composable () -> Unit) {
    val darkScheme = darkColorScheme(
        primary = Color(0xFF38BDF8),
        secondary = Color(0xFF818CF8),
        background = Color(0xFF0B0F19),
        surface = Color(0xFF131A2A),
        surfaceVariant = Color(0xFF1E293B),
        onBackground = Color(0xFFF8FAFC),
        onSurface = Color(0xFFF1F5F9)
    )
    MaterialTheme(colorScheme = darkScheme, content = content)
}

data class ColorPreset(val name: String, val r: Int, val g: Int, val b: Int)

val COLOR_PRESETS = listOf(
    ColorPreset("Pure White", 255, 255, 255),
    ColorPreset("Warm Glow", 255, 165, 70),
    ColorPreset("Crimson Red", 255, 20, 20),
    ColorPreset("Electric Blue", 20, 110, 255),
    ColorPreset("Emerald", 20, 235, 95),
    ColorPreset("Cyber Purple", 175, 45, 255),
    ColorPreset("Cyan Ice", 0, 240, 255),
    ColorPreset("Sunset Gold", 255, 110, 0)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurplifeControllerScreen() {
    val context = LocalContext.current
    val bleManager = remember { SurplifeBleManager(context) }
    val prefs = remember { DevicePreferences(context) }
    val initialConfig = remember { prefs.loadConfig() }

    val connectionStatus by bleManager.connectionStatus.collectAsState()
    val scannedDevices by bleManager.scannedDevices.collectAsState()
    val connectedName by bleManager.connectedDeviceName.collectAsState()
    val connectedAddress by bleManager.connectedDeviceAddress.collectAsState()
    val statusMessage by bleManager.statusMessage.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var isPowerOn by remember { mutableStateOf(true) }

    // Solid color state
    var red by remember { mutableFloatStateOf(56f) }
    var green by remember { mutableFloatStateOf(189f) }
    var blue by remember { mutableFloatStateOf(248f) }
    var brightness by remember { mutableFloatStateOf(100f) }

    // SPI Effects state
    var selectedEffectId by remember { mutableIntStateOf(1) }
    var effectSpeed by remember { mutableFloatStateOf(65f) }

    // Hardware SPI Setup state (Pixel QTY <= 2048, RGB Order, IC Type)
    var pixelCount by remember { mutableIntStateOf(initialConfig.pixelCount) }
    var colorOrder by remember { mutableStateOf(initialConfig.colorOrder) }
    var icType by remember { mutableStateOf(initialConfig.icType) }
    var savedAddress by remember { mutableStateOf(initialConfig.savedAddress) }
    var savedName by remember { mutableStateOf(initialConfig.savedName) }

    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (bleManager.isBluetoothEnabled()) {
            bleManager.startScan()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val allGranted = perms.values.all { it }
        if (allGranted) {
            if (!bleManager.isBluetoothEnabled()) {
                enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else {
                bleManager.startScan()
            }
        }
    }

    fun requestPermissionsAndScan() {
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else if (!bleManager.isBluetoothEnabled()) {
            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            bleManager.startScan()
        }
    }

    DisposableEffect(Unit) {
        onDispose { bleManager.disconnect(silent = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Surplife BT SPI",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            text = statusMessage,
                            fontSize = 12.sp,
                            color = if (connectionStatus == ConnectionStatus.CONNECTED)
                                Color(0xFF4ADE80) else Color(0xFF94A3B8)
                        )
                    }
                },
                actions = {
                    if (connectionStatus == ConnectionStatus.CONNECTED) {
                        IconButton(onClick = {
                            isPowerOn = !isPowerOn
                            bleManager.setPower(isPowerOn)
                        }) {
                            Icon(
                                imageVector = Icons.Default.PowerSettingsNew,
                                contentDescription = "Power",
                                tint = if (isPowerOn) Color(0xFF4ADE80) else Color(0xFFEF4444)
                            )
                        }
                        IconButton(onClick = { bleManager.disconnect() }) {
                            Icon(
                                imageVector = Icons.Default.BluetoothDisabled,
                                contentDescription = "Disconnect",
                                tint = Color(0xFFF87171)
                            )
                        }
                    } else {
                        IconButton(onClick = { requestPermissionsAndScan() }) {
                            Icon(
                                imageVector = Icons.Default.BluetoothSearching,
                                contentDescription = "Scan",
                                tint = Color(0xFF38BDF8)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Bluetooth, contentDescription = "Connect") },
                    label = { Text("Device") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Palette, contentDescription = "Colors") },
                    label = { Text("Solid Color") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "SPI FX") },
                    label = { Text("SPI Effects") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "SPI Setup") },
                    label = { Text("SPI Setup") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (selectedTab) {
                0 -> DeviceConnectionTab(
                    connectionStatus = connectionStatus,
                    connectedName = connectedName,
                    connectedAddress = connectedAddress,
                    scannedDevices = scannedDevices,
                    savedAddress = savedAddress,
                    savedName = savedName,
                    onScanClick = { requestPermissionsAndScan() },
                    onStopScanClick = { bleManager.stopScan() },
                    onConnectDevice = { addr, name ->
                        bleManager.connect(addr, name)
                    },
                    onSaveFavorite = {
                        val addr = connectedAddress
                        val nm = connectedName ?: "Surplife BT SPI"
                        if (!addr.isNullOrBlank()) {
                            prefs.saveController(addr, nm, pixelCount, colorOrder, icType)
                            savedAddress = addr
                            savedName = nm
                        }
                    }
                )

                1 -> SolidColorTab(
                    red = red,
                    green = green,
                    blue = blue,
                    brightness = brightness,
                    isPowerOn = isPowerOn,
                    onTogglePower = {
                        isPowerOn = !isPowerOn
                        bleManager.setPower(isPowerOn)
                    },
                    onColorChange = { r, g, b ->
                        red = r
                        green = g
                        blue = b
                        isPowerOn = true
                        bleManager.setSolidColor(
                            r.toInt(),
                            g.toInt(),
                            b.toInt(),
                            brightness.toInt(),
                            colorOrder
                        )
                    },
                    onBrightnessChange = { newBright ->
                        brightness = newBright
                        bleManager.setSolidColor(
                            red.toInt(),
                            green.toInt(),
                            blue.toInt(),
                            brightness.toInt(),
                            colorOrder
                        )
                    }
                )

                2 -> SpiEffectsTab(
                    selectedEffectId = selectedEffectId,
                    speed = effectSpeed,
                    brightness = brightness,
                    onSelectEffect = { id ->
                        selectedEffectId = id
                        isPowerOn = true
                        bleManager.setSpiEffect(id, effectSpeed.toInt(), brightness.toInt())
                    },
                    onSpeedChange = { newSpeed ->
                        effectSpeed = newSpeed
                        bleManager.setSpiEffect(selectedEffectId, newSpeed.toInt(), brightness.toInt())
                    },
                    onBrightnessChange = { newBright ->
                        brightness = newBright
                        bleManager.setSpiEffect(selectedEffectId, effectSpeed.toInt(), newBright.toInt())
                    }
                )

                3 -> SpiHardwareSetupTab(
                    pixelCount = pixelCount,
                    colorOrder = colorOrder,
                    icType = icType,
                    onPixelCountChange = { pixelCount = it.coerceIn(1, 2048) },
                    onColorOrderChange = { colorOrder = it },
                    onIcTypeChange = { icType = it },
                    onApplyHardwareConfig = {
                        bleManager.applySpiHardwareConfig(pixelCount, icType, colorOrder)
                        if (!connectedAddress.isNullOrBlank()) {
                            prefs.saveController(
                                connectedAddress!!,
                                connectedName ?: "Surplife BT SPI",
                                pixelCount,
                                colorOrder,
                                icType
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun DeviceConnectionTab(
    connectionStatus: ConnectionStatus,
    connectedName: String?,
    connectedAddress: String?,
    scannedDevices: List<com.adam.surplifespi.ble.ScannedBleDevice>,
    savedAddress: String,
    savedName: String,
    onScanClick: () -> Unit,
    onStopScanClick: () -> Unit,
    onConnectDevice: (String, String) -> Unit,
    onSaveFavorite: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (connectionStatus == ConnectionStatus.CONNECTED && connectedAddress != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F2922)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text(
                                    "ACTIVE CONTROLLER",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF4ADE80)
                                )
                                Text(
                                    connectedName ?: "Surplife SPI",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    connectedAddress,
                                    fontSize = 13.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onSaveFavorite,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.BookmarkAdded, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Save Controller for Quick Reconnect")
                        }
                    }
                }
            }
        }

        if (savedAddress.isNotBlank() && savedAddress != connectedAddress) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .padding(16.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SAVED CONTROLLER",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8)
                            )
                            Text(savedName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(savedAddress, fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                        Button(onClick = { onConnectDevice(savedAddress, savedName) }) {
                            Text("Quick Connect")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        if (connectionStatus == ConnectionStatus.SCANNING) onStopScanClick()
                        else onScanClick()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        if (connectionStatus == ConnectionStatus.SCANNING) Icons.Default.Stop
                        else Icons.Default.Search,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (connectionStatus == ConnectionStatus.SCANNING) "Stop Scan"
                        else "Scan for Surplife Strip"
                    )
                }
            }
        }

        item {
            Text(
                "Nearby Bluetooth Controllers (${scannedDevices.size})",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = Color(0xFF94A3B8)
            )
        }

        items(scannedDevices) { device ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (device.isLikelySurplife) Color(0xFF17253B)
                    else MaterialTheme.colorScheme.surface
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onConnectDevice(device.address, device.name) }
            ) {
                Row(
                    modifier = Modifier
                        .padding(14.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(device.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            if (device.isLikelySurplife) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = Color(0xFF0284C7),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        "SURPLIFE / LEDNET",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(device.address, fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                    Text("${device.rssi} dBm", fontSize = 12.sp, color = Color(0xFF64748B))
                }
            }
        }
    }
}

@Composable
fun SolidColorTab(
    red: Float,
    green: Float,
    blue: Float,
    brightness: Float,
    isPowerOn: Boolean,
    onTogglePower: () -> Unit,
    onColorChange: (Float, Float, Float) -> Unit,
    onBrightnessChange: (Float) -> Unit
) {
    val previewColor = Color(red.toInt(), green.toInt(), blue.toInt())

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Live color preview bar simulating the LED strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isPowerOn) Brush.horizontalGradient(
                            listOf(previewColor.copy(alpha = 0.7f), previewColor, previewColor.copy(alpha = 0.7f))
                        ) else Brush.horizontalGradient(listOf(Color(0xFF1E293B), Color(0xFF0F172A)))
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FilledTonalButton(onClick = onTogglePower) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPowerOn) "ON" else "OFF", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "RGB(${red.toInt()}, ${green.toInt()}, ${blue.toInt()}) • ${brightness.toInt()}%",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        item {
            Text("Quick Presets", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(COLOR_PRESETS) { preset ->
                    val swatch = Color(preset.r, preset.g, preset.b)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            onColorChange(preset.r.toFloat(), preset.g.toFloat(), preset.b.toFloat())
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(preset.name, fontSize = 11.sp, color = Color(0xFFCBD5E1))
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Master Brightness: ${brightness.toInt()}%", fontWeight = FontWeight.Bold)
                    Slider(
                        value = brightness,
                        onValueChange = onBrightnessChange,
                        valueRange = 1f..100f
                    )

                    Spacer(Modifier.height(8.dp))
                    Text("Red: ${red.toInt()}", color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = red,
                        onValueChange = { onColorChange(it, green, blue) },
                        valueRange = 0f..255f,
                        colors = SliderDefaults.colors(thumbColor = Color.Red, activeTrackColor = Color.Red)
                    )

                    Text("Green: ${green.toInt()}", color = Color(0xFF4ADE80), fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = green,
                        onValueChange = { onColorChange(red, it, blue) },
                        valueRange = 0f..255f,
                        colors = SliderDefaults.colors(thumbColor = Color.Green, activeTrackColor = Color.Green)
                    )

                    Text("Blue: ${blue.toInt()}", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = blue,
                        onValueChange = { onColorChange(red, green, it) },
                        valueRange = 0f..255f,
                        colors = SliderDefaults.colors(thumbColor = Color.Cyan, activeTrackColor = Color.Cyan)
                    )
                }
            }
        }
    }
}

@Composable
fun SpiEffectsTab(
    selectedEffectId: Int,
    speed: Float,
    brightness: Float,
    onSelectEffect: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onBrightnessChange: (Float) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Animation Speed: ${speed.toInt()}%", fontWeight = FontWeight.SemiBold)
                    Slider(value = speed, onValueChange = onSpeedChange, valueRange = 1f..100f)

                    Text("Effect Brightness: ${brightness.toInt()}%", fontWeight = FontWeight.SemiBold)
                    Slider(value = brightness, onValueChange = onBrightnessChange, valueRange = 1f..100f)
                }
            }
        }

        item {
            Text(
                "Addressable SPI Symphony Modes",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        items(SurplifeBleProtocol.BUILT_IN_EFFECTS) { effect ->
            val isSelected = effect.id == selectedEffectId
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) Color(0xFF1D4ED8)
                    else MaterialTheme.colorScheme.surface
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectEffect(effect.id) }
            ) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(effect.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "Mode #${effect.id} • ${effect.category}",
                            fontSize = 12.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    if (isSelected) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Active")
                    }
                }
            }
        }
    }
}

@Composable
fun SpiHardwareSetupTab(
    pixelCount: Int,
    colorOrder: SurplifeBleProtocol.ColorOrder,
    icType: SurplifeBleProtocol.IcType,
    onPixelCountChange: (Int) -> Unit,
    onColorOrderChange: (SurplifeBleProtocol.ColorOrder) -> Unit,
    onIcTypeChange: (SurplifeBleProtocol.IcType) -> Unit,
    onApplyHardwareConfig: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Surplife BT SPI Strip Calibration",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        "Matches your USB 5V controller specs (PIXEL QTY ≤ 2048).",
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )

                    Spacer(Modifier.height(16.dp))

                    // Pixel Count Slider + Quick Buttons
                    Text("Pixel Quantity: $pixelCount LEDs", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = pixelCount.toFloat(),
                        onValueChange = { onPixelCountChange(it.toInt()) },
                        valueRange = 1f..2048f
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 150, 300, 600).forEach { presetCount ->
                            FilterChip(
                                selected = pixelCount == presetCount,
                                onClick = { onPixelCountChange(presetCount) },
                                label = { Text("$presetCount") }
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // RGB Channel Swap / Color Order
                    Text(
                        "RGB Signal Channel Order (Swap if Red/Green are inverted)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SurplifeBleProtocol.ColorOrder.entries) { order ->
                            FilterChip(
                                selected = colorOrder == order,
                                onClick = { onColorOrderChange(order) },
                                label = { Text(order.label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Addressable IC Type
                    Text("Addressable LED Chipset (IC)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SurplifeBleProtocol.IcType.entries) { ic ->
                            FilterChip(
                                selected = icType == ic,
                                onClick = { onIcTypeChange(ic) },
                                label = { Text(ic.label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    Button(
                        onClick = onApplyHardwareConfig,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Write Calibration to Controller")
                    }
                }
            }
        }
    }
}
