package pl.adkomtel.hostdeck
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import android.content.Context
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val LicenseFallbackText =
    "GNU General Public License v3.0\n\nThe complete license text is available in the HostDeck repository."

enum class MouseButtonShape(val preferenceKey: String) {
    Rounded("rounded"),
    Pill("pill"),
    Square("square");

    companion object {
        fun fromPreference(value: String?): MouseButtonShape =
            entries.firstOrNull { it.preferenceKey == value } ?: Rounded
    }
}

private fun MouseButtonShape.toComposeShape(): Shape = when (this) {
    MouseButtonShape.Rounded -> RoundedCornerShape(14.dp)
    MouseButtonShape.Pill -> CircleShape
    MouseButtonShape.Square -> RectangleShape
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val prefs = remember { context.getSharedPreferences("kodi_pro_prefs", Context.MODE_PRIVATE) }
            var themeMode by remember {
                mutableStateOf(AppThemeMode.fromCode(prefs.getString("theme_mode", AppThemeMode.DARK.code)))
            }
            var accentColor by remember {
                mutableStateOf(AppAccentColor.fromCode(prefs.getString("accent_color", AppAccentColor.CYAN.code)))
            }
            val palette = remember(themeMode, accentColor) { buildAppPalette(themeMode, accentColor) }

            MaterialTheme(colorScheme = palette.colorScheme.copy(onSurface = palette.textPrimary, onBackground = palette.textPrimary, onSurfaceVariant = palette.textSecondary, primary = palette.accent,
                secondaryContainer = palette.accent.copy(alpha = 0.28f).compositeOver(palette.surfaceCard), onSecondaryContainer = palette.textPrimary,
                primaryContainer = palette.accent.copy(alpha = 0.28f).compositeOver(palette.surfaceCard), onPrimaryContainer = palette.textPrimary,
                surfaceTint = palette.accent, surfaceContainerLowest = palette.surfaceCard, surfaceContainerLow = palette.surfaceCard,
                surfaceContainer = palette.surfaceCard, surfaceContainerHigh = palette.surfaceCard, surfaceContainerHighest = palette.surfaceCard)) {
                Surface(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                    color = palette.colorScheme.background
                ) {
                    HostDeckApp(
                        palette = palette,
                        themeMode = themeMode,
                        accentColor = accentColor,
                        onAppearanceChanged = { newMode, newAccent ->
                            themeMode = newMode
                            accentColor = newAccent
                            prefs.edit()
                                .putString("theme_mode", newMode.code)
                                .putString("accent_color", newAccent.code)
                                .apply()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostDeckApp(
    palette: AppPalette,
    themeMode: AppThemeMode,
    accentColor: AppAccentColor,
    onAppearanceChanged: (AppThemeMode, AppAccentColor) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = remember { context.getSharedPreferences("kodi_pro_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var kdeState by remember { mutableStateOf(KdeConnectState()) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0=Pilot, 1=Media, 2=Opcje, 3=Mysz
    val requiresLocalNetworkPermission = Build.VERSION.SDK_INT >= 37
    var hasLocalNetworkPermission by remember(context, requiresLocalNetworkPermission) {
        mutableStateOf(
            !requiresLocalNetworkPermission ||
                context.checkSelfPermission(LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasLocalNetworkPermission = granted
    }
    val kdeClient = remember(context) {
        KdeConnectClient(context) { newState -> kdeState = newState }
    }

    LaunchedEffect(requiresLocalNetworkPermission, hasLocalNetworkPermission) {
        if (requiresLocalNetworkPermission && !hasLocalNetworkPermission) {
            localNetworkPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
        }
    }

    LaunchedEffect(kdeClient, hasLocalNetworkPermission, selectedTab) {
        if (hasLocalNetworkPermission && selectedTab >= 2) {
            withContext(Dispatchers.IO) { kdeClient.start() }
        }
    }

    DisposableEffect(kdeClient) {
        onDispose { kdeClient.stop() }
    }

    var ipAddress by remember { mutableStateOf(prefs.getString("ip", "") ?: "") }
    var port by remember {
        mutableStateOf(
            prefs.getString("port", "8080")
                ?.takeIf { it.isNotBlank() }
                ?.let { if (it == "9090") "8080" else it }
                ?: "8080"
        )
    }
    LaunchedEffect(Unit) {
        if (prefs.getString("port", "8080") == "9090") {
            prefs.edit().putString("port", "8080").apply()
        }
    }
    var password by remember { mutableStateOf(SecurePassword.load(prefs)) }
    var username by remember { mutableStateOf(prefs.getString("username", "kodi") ?: "kodi") }
    var savedDeviceName by remember { mutableStateOf(prefs.getString("device_name", "") ?: "") }
    var selectedLanguage by remember {
        mutableStateOf(AppLanguage.fromCode(prefs.getString("language", java.util.Locale.getDefault().language)))
    }
    val strings = remember(selectedLanguage) { stringsFor(selectedLanguage) }

    var discoveredDevices by remember { mutableStateOf<List<DiscoveredKodi>>(emptyList()) }
    var isConnected by remember { mutableStateOf<Boolean?>(null) }
    var authFailed by remember { mutableStateOf(false) }
    var remoteDeviceName by remember { mutableStateOf<String?>(null) }
    var nowPlaying by remember {
        mutableStateOf(NowPlayingState(title = stringsFor(AppLanguage.fromCode(prefs.getString("language", java.util.Locale.getDefault().language))).nothingPlaying))
    }

    var showSettings by remember { mutableStateOf(false) }
    var showAppearanceSettings by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("") }
    var showKeyboardSheet by remember { mutableStateOf(false) }
    var mouseScrollOnRight by remember {
        mutableStateOf(prefs.getBoolean("mouse_scroll_on_right", true))
    }
    var mouseButtonShape by remember {
        mutableStateOf(MouseButtonShape.fromPreference(prefs.getString("mouse_button_shape", null)))
    }
    var mouseVolumeAtTop by remember {
        mutableStateOf(prefs.getBoolean("mouse_volume_at_top", false))
    }

    val discoveredMatch = remember(discoveredDevices, ipAddress, port) {
        discoveredDevices.firstOrNull { it.host == ipAddress && it.port.toString() == port }
            ?: discoveredDevices.firstOrNull { it.host == ipAddress }
    }

    val connectedDeviceLabel = remember(remoteDeviceName, discoveredMatch, savedDeviceName, ipAddress, strings) {
        when {
            !remoteDeviceName.isNullOrBlank() -> remoteDeviceName!!
            discoveredMatch != null && discoveredMatch.name.isNotBlank() -> discoveredMatch.name
            savedDeviceName.isNotBlank() -> savedDeviceName
            ipAddress.isNotBlank() -> "Kodi"
            else -> strings.scanning
        }
    }

    fun haptic() {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun savePreferences(
        newIp: String,
        newPort: String,
        newPass: String,
        newLang: AppLanguage = selectedLanguage,
        newTheme: AppThemeMode = themeMode,
        newAccent: AppAccentColor = accentColor,
        newDeviceName: String = savedDeviceName
    ) {
        val cleanIp = newIp.trim()
        val cleanPort = newPort.trim().ifEmpty { "8080" }
        val resolvedName = if (cleanIp != ipAddress) {
            newDeviceName.trim()
        } else {
            newDeviceName.trim()
        }
        ipAddress = cleanIp
        port = cleanPort
        password = newPass
        selectedLanguage = newLang
        savedDeviceName = resolvedName
        onAppearanceChanged(newTheme, newAccent)
        prefs.edit()
            .putString("ip", ipAddress)
            .putString("port", port)
            .putString("password", SecurePassword.encrypt(password))
            .putString("device_name", savedDeviceName)
            .putString("language", newLang.code)
            .putString("theme_mode", newTheme.code)
            .putString("accent_color", newAccent.code)
            .apply()
    }

    val kodi = remember(ipAddress, port, password, username) {
        if (ipAddress.isNotBlank()) {
            KodiClient(
                host = ipAddress,
                port = port.toIntOrNull() ?: 8080,
                username = username,
                password = password
            )
        } else null
    }

    // Automatyczne wykrywanie Kodi przez mDNS / NSD
    DisposableEffect(context) {
        val discovery = KodiDiscovery(context) { devices ->
            discoveredDevices = devices
            val currentMatch = devices.firstOrNull { it.host == ipAddress && it.port.toString() == port }
                ?: devices.firstOrNull { it.host == ipAddress }
            if (devices.isNotEmpty() && ipAddress.isBlank()) {
                val first = devices.first()
                savePreferences(
                    newIp = first.host,
                    newPort = first.port.toString(),
                    newPass = password,
                    newLang = selectedLanguage,
                    newTheme = themeMode,
                    newAccent = accentColor,
                    newDeviceName = first.name
                )
            } else if (currentMatch != null) {
                val match = currentMatch
                if (match.name.isNotBlank() && match.name != savedDeviceName) {
                    savedDeviceName = match.name
                    prefs.edit().putString("device_name", match.name).apply()
                }
            }
        }
        val lifecycle = (context as? androidx.activity.ComponentActivity)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) discovery.start()
            else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) discovery.stop()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            discovery.stop()
        }
    }

    // Cykliczne odswiezanie stanu "Teraz odtwarzane" oraz nazwy urzadzenia co 2 sekundy
    LaunchedEffect(kodi, strings) {
        if (kodi == null) {
            isConnected = false
            authFailed = false
            remoteDeviceName = null
            nowPlaying = NowPlayingState(title = strings.nothingPlaying)
            return@LaunchedEffect
        }
        remoteDeviceName = null
        while (true) {
            val ok = kodi.ping()
            isConnected = ok
            authFailed = kodi.lastError == KodiError.AUTH
            if (ok) {
                coroutineScope {
                    val deviceName = if (remoteDeviceName.isNullOrBlank()) {
                        async { kodi.getConnectedDeviceName() }
                    } else null
                    val playback = async { kodi.getNowPlaying(defaultTitle = strings.nothingPlaying) }
                    nowPlaying = playback.await()
                    deviceName?.await()?.takeIf { it.isNotBlank() }?.let { fetchedName ->
                        remoteDeviceName = fetchedName
                        if (fetchedName != savedDeviceName) {
                            savedDeviceName = fetchedName
                            prefs.edit().putString("device_name", fetchedName).apply()
                        }
                    }
                }
            }
            delay(2000)
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr
    ) {
    if (showSettings) {
        SettingsDialog(
            ip = ipAddress,
            port = port,
            password = password,
            username = username,
            palette = palette,
            strings = strings,
            onDismiss = { showSettings = false },
            onSave = { i, p, user, pw ->
                username = user.trim()
                prefs.edit().putString("username", username).apply()
                val nameForIp = if (i.trim() == ipAddress) savedDeviceName else ""
                savePreferences(i, p, pw, newDeviceName = nameForIp)
                showSettings = false
            }
        )
    }

    if (showAppearanceSettings) {
        AppearanceSettingsDialog(
            language = selectedLanguage,
            themeMode = themeMode,
            accentColor = accentColor,
            mouseScrollOnRight = mouseScrollOnRight,
            mouseButtonShape = mouseButtonShape,
            mouseVolumeAtTop = mouseVolumeAtTop,
            palette = palette,
            strings = strings,
            onDismiss = { showAppearanceSettings = false },
            onSave = { language, mode, accent, scrollOnRight, buttonShape, volumeAtTop ->
                savePreferences(
                    ipAddress,
                    port,
                    password,
                    newLang = language,
                    newTheme = mode,
                    newAccent = accent
                )
                mouseScrollOnRight = scrollOnRight
                mouseButtonShape = buttonShape
                mouseVolumeAtTop = volumeAtTop
                prefs.edit()
                    .putBoolean("mouse_scroll_on_right", scrollOnRight)
                    .putString("mouse_button_shape", buttonShape.preferenceKey)
                    .putBoolean("mouse_volume_at_top", volumeAtTop)
                    .apply()
            }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            strings = strings,
            palette = palette,
            onDismiss = { showAboutDialog = false },
            onOpenLicense = {
                licenseText = try {
                    context.assets.open("LICENSE.txt").bufferedReader().use { it.readText() }
                } catch (_: Exception) {
                    LicenseFallbackText
                }
                showLicenseDialog = true
            }
        )
    }

    if (showLicenseDialog) {
        LicenseDialog(
            text = licenseText,
            strings = strings,
            palette = palette,
            onDismiss = { showLicenseDialog = false }
        )
    }

    if (showKeyboardSheet && kodi != null) {
        KeyboardAndStreamDialog(
            strings = strings,
            palette = palette,
            onDismiss = { showKeyboardSheet = false },
            onSendText = { txt -> scope.launch { kodi.sendText(txt) } },
            onPlayUrl = { url -> scope.launch { kodi.playUrl(url) } }
        )
    }

    SideEffect { appButtonShape = mouseButtonShape }
    LaunchedEffect(kdeState.pairedDeviceId, kdeState.devices) {
        kdeState.devices.firstOrNull { it.id == kdeState.pairedDeviceId }?.host
            ?.takeIf { it.isNotBlank() }
            ?.let { prefs.edit().putString("wol_host", it).apply() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = palette.drawerBg,
                drawerContentColor = palette.textPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "HostDeck",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent
                                )
                            Text(
                                text = connectedDeviceLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_full),
                            contentDescription = null,
                            modifier = Modifier
                                .size(72.dp)
                                .offset(y = (-6).dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = palette.dividerColor)
                    Spacer(modifier = Modifier.height(10.dp))

                    NavigationDrawerItem(shape = buttonShapeNow(), 
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text(strings.drawerAppearance) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            showAppearanceSettings = true
                        }
                    )
                    NavigationDrawerItem(shape = buttonShapeNow(), 
                        icon = { Icon(Icons.Default.Public, contentDescription = null) },
                        label = { Text(strings.website) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://fairmods.blogspot.com/2026/12/hostdeck-android-pilot-kodi-mysz-laptopa.html")
                                )
                            )
                        }
                    )
                    NavigationDrawerItem(shape = buttonShapeNow(), 
                        icon = { Icon(Icons.Default.Code, contentDescription = null) },
                        label = { Text(strings.sourceCode) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/adkomtel-web/HostDeck")
                                )
                            )
                        }
                    )
                    NavigationDrawerItem(shape = buttonShapeNow(), 
                        icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                        label = { Text(strings.supportCreator) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://buycoffee.to/fairmods"))
                            )
                        }
                    )
                    NavigationDrawerItem(shape = buttonShapeNow(),
                        icon = { Icon(Icons.Default.Payment, contentDescription = null) },
                        label = { Text(tx(strings, "Wsparcie PayPal", "PayPal support")) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://paypal.me/AdamKonarzycki"))
                            )
                        }
                    )
                    NavigationDrawerItem(shape = buttonShapeNow(), 
                        icon = { Icon(Icons.Default.Info, contentDescription = null) },
                        label = { Text(strings.about) },
                        selected = false,
                        onClick = {
                            haptic()
                            scope.launch { drawerState.close() }
                            showAboutDialog = true
                        }
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.topBarBg)
                        .padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = {
                                    haptic()
                                    scope.launch { drawerState.open() }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = strings.menu,
                                    tint = palette.textPrimary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(
                                        color = when (isConnected) {
                                            true -> Color(0xFF4CAF50)
                                            false -> Color(0xFFF44336)
                                            null -> Color(0xFFFFB300)
                                        },
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "HostDeck",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = connectedDeviceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isConnected == true) palette.accent else palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (selectedTab <= 1) Row {
                            IconButton(onClick = { showKeyboardSheet = true }) {
                                Icon(Icons.Default.Keyboard, contentDescription = strings.keyboardUrl, tint = palette.accent)
                            }
                            IconButton(onClick = { showSettings = true }) {
                                Icon(Icons.Default.Settings, contentDescription = strings.settings, tint = palette.textPrimary)
                            }
                        }
                    }

                    if (discoveredDevices.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 10.dp, top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            discoveredDevices.forEach { dev ->
                                FilterChip(shape = buttonShapeNow(), 
                                    selected = dev.host == ipAddress && dev.port.toString() == port,
                                    onClick = {
                                        haptic()
                                        savePreferences(
                                            newIp = dev.host,
                                            newPort = dev.port.toString(),
                                            newPass = password,
                                            newLang = selectedLanguage,
                                            newTheme = themeMode,
                                            newAccent = accentColor,
                                            newDeviceName = dev.name
                                        )
                                    },
                                    label = { Text(dev.name) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Tv, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                    }
                    if (selectedTab != 3 && ipAddress.isNotBlank() && isConnected == false) {
                        TextButton(shape = buttonShapeNow(), 
                            onClick = { showSettings = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (authFailed) tx(strings, "Błędna nazwa użytkownika lub hasło Kodi. Dotknij, aby poprawić", "Wrong Kodi username or password. Tap to fix")
                                else tx(strings, "Brak połączenia z Kodi. Dotknij, aby sprawdzić ustawienia", "No connection to Kodi. Tap to check the settings"),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = palette.topBarBg) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.SettingsRemote, contentDescription = strings.tabRemote) },
                        label = { Text(strings.tabRemote) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.VideoLibrary, contentDescription = strings.tabMedia) },
                        label = { Text(strings.tabMedia) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Tune, contentDescription = strings.tabOptions) },
                        label = { Text(strings.tabOptions) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Mouse, contentDescription = strings.mouseTab) },
                        label = { Text(strings.mouseTab) }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val pagerState = rememberPagerState(initialPage = selectedTab) { 4 }
                LaunchedEffect(selectedTab) {
                    if (pagerState.currentPage != selectedTab) pagerState.animateScrollToPage(selectedTab)
                }
                LaunchedEffect(pagerState) {
                    var last = pagerState.settledPage
                    snapshotFlow { pagerState.settledPage }.collect {
                        if (it != last) {
                            last = it
                            selectedTab = it
                        }
                    }
                }
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> RemoteTabScreen(
                        kodi = kodi,
                        nowPlaying = nowPlaying,
                        strings = strings,
                        palette = palette,
                        onHaptic = { haptic() }
                    )
                    1 -> MediaLibraryTabScreen(
                        kodi = kodi,
                        strings = strings,
                        palette = palette,
                        onHaptic = { haptic() }
                    )
                    2 -> SystemToolsTabScreen(
                        kodi = kodi,
                        kde = kdeClient,
                        deviceName = kdeState.pairedDeviceName,
                        strings = strings,
                        palette = palette,
                        onHaptic = { haptic() }
                    )
                    3 -> MouseTabScreen(
                        client = kdeClient,
                        kdeState = kdeState,
                        strings = strings,
                        palette = palette,
                        scrollOnRight = mouseScrollOnRight,
                        buttonShape = mouseButtonShape,
                        volumeAtTop = mouseVolumeAtTop
                    )
                }
                }
            }
        }
    }

    // Zarejestrowany po tresci, wiec ma pierwszenstwo przed innymi
    androidx.activity.compose.BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
}
}

// ==========================================
// ZAKLADKA 1: PILOT + NOW PLAYING
// ==========================================
@Composable
fun RemoteTabScreen(
    kodi: KodiClient?,
    nowPlaying: NowPlayingState,
    strings: UiStrings,
    palette: AppPalette,
    onHaptic: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var seekSliderPos by remember { mutableFloatStateOf(nowPlaying.percentage) }
    var isDraggingSeek by remember { mutableStateOf(false) }

    LaunchedEffect(nowPlaying.percentage) {
        if (!isDraggingSeek) {
            seekSliderPos = nowPlaying.percentage
        }
    }

    var volSliderPos by remember { mutableFloatStateOf(nowPlaying.volume.toFloat()) }
    var isDraggingVol by remember { mutableStateOf(false) }

    LaunchedEffect(nowPlaying.volume) {
        if (!isDraggingVol) {
            volSliderPos = nowPlaying.volume.toFloat()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val screenHeight = maxHeight
    Column(
        // W poziomie ekran jest niski, wiec pilot sie przewija
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = screenHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.borderColor, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = palette.surfaceCard),
            shape = panelShape()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (nowPlaying.isActive) strings.nowPlaying else strings.readyToWork,
                        style = if (nowPlaying.isActive) {
                            MaterialTheme.typography.labelSmall
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        color = palette.accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (nowPlaying.isActive) nowPlaying.title else strings.nothingPlaying,
                        style = if (nowPlaying.isActive) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = if (nowPlaying.isActive) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (nowPlaying.subtitle.isNotEmpty()) {
                        Text(
                            text = nowPlaying.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (nowPlaying.isActive) {
                    Slider(
                        value = seekSliderPos,
                        onValueChange = {
                            isDraggingSeek = true
                            seekSliderPos = it
                        },
                        onValueChangeFinished = {
                            val target = seekSliderPos
                            scope.launch {
                                kodi?.seekPercentage(target)
                                isDraggingSeek = false
                            }
                        },
                        valueRange = 0f..100f,
                        modifier = Modifier.height(28.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatSeconds(nowPlaying.elapsedSeconds), style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text(formatSeconds(nowPlaying.totalSeconds), style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ProButton(Icons.Default.Home, strings.home, palette = palette) { onHaptic(); scope.launch { kodi?.home() } }
            ProButton(Icons.Default.Info, strings.info, palette = palette) { onHaptic(); scope.launch { kodi?.info() } }
            ProButton(Icons.Default.Menu, strings.menu, palette = palette) { onHaptic(); scope.launch { kodi?.contextMenu() } }
            ProButton(Icons.Default.VideoSettings, strings.osd, palette = palette) { onHaptic(); scope.launch { kodi?.showOSD() } }
        }

        Box(
            modifier = Modifier
                .size(220.dp)
                .background(palette.surfaceCard, CircleShape)
                .border(1.5.dp, palette.borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = { onHaptic(); scope.launch { kodi?.up() } },
                modifier = Modifier.align(Alignment.TopCenter).padding(6.dp).size(54.dp)
            ) { Icon(Icons.Default.KeyboardArrowUp, strings.up, tint = palette.textPrimary, modifier = Modifier.size(34.dp)) }

            IconButton(
                onClick = { onHaptic(); scope.launch { kodi?.down() } },
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp).size(54.dp)
            ) { Icon(Icons.Default.KeyboardArrowDown, strings.down, tint = palette.textPrimary, modifier = Modifier.size(34.dp)) }

            IconButton(
                onClick = { onHaptic(); scope.launch { kodi?.left() } },
                modifier = Modifier.align(Alignment.CenterStart).padding(6.dp).size(54.dp)
            ) { Icon(Icons.Default.KeyboardArrowLeft, strings.left, tint = palette.textPrimary, modifier = Modifier.size(34.dp)) }

            IconButton(
                onClick = { onHaptic(); scope.launch { kodi?.right() } },
                modifier = Modifier.align(Alignment.CenterEnd).padding(6.dp).size(54.dp)
            ) { Icon(Icons.Default.KeyboardArrowRight, strings.right, tint = palette.textPrimary, modifier = Modifier.size(34.dp)) }

            FilledIconButton(shape = buttonShapeNow(), 
                onClick = { onHaptic(); scope.launch { kodi?.select() } },
                modifier = Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = palette.accent,
                    contentColor = if (palette.isLight || palette.accent == Color.White) Color.Black else Color.White
                )
            ) { Text("OK", fontWeight = FontWeight.Bold) }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ProButton(Icons.AutoMirrored.Filled.ArrowBack, strings.back, palette = palette) { onHaptic(); scope.launch { kodi?.back() } }
            ProButton(Icons.Default.FastRewind, strings.rewind, palette = palette) { onHaptic(); scope.launch { kodi?.seekStep("smallbackward") } }
            ProButton(
                icon = if (nowPlaying.speed != 0) Icons.Default.Pause else Icons.Default.PlayArrow,
                desc = strings.playPause,
                highlight = true,
                palette = palette
            ) { onHaptic(); scope.launch { kodi?.playPause() } }
            ProButton(Icons.Default.FastForward, strings.forward, palette = palette) { onHaptic(); scope.launch { kodi?.seekStep("smallforward") } }
            ProButton(Icons.Default.Stop, strings.stop, palette = palette) { onHaptic(); scope.launch { kodi?.stop() } }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = { onHaptic(); scope.launch { kodi?.mute() } }) {
                Icon(
                    imageVector = if (nowPlaying.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = strings.mute,
                    tint = if (nowPlaying.isMuted) Color(0xFFF44336) else palette.accent
                )
            }
            IconButton(
                onClick = {
                    onHaptic()
                    val targetVolume = (volSliderPos.toInt() - 5).coerceIn(0, 100)
                    volSliderPos = targetVolume.toFloat()
                    scope.launch { kodi?.setVolume(targetVolume) }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                    contentDescription = strings.volumeDown,
                    tint = palette.textPrimary
                )
            }
            Slider(
                value = volSliderPos,
                onValueChange = {
                    isDraggingVol = true
                    volSliderPos = it
                },
                onValueChangeFinished = {
                    val targetVol = volSliderPos.toInt()
                    scope.launch {
                        kodi?.setVolume(targetVol)
                        isDraggingVol = false
                    }
                },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    onHaptic()
                    val targetVolume = (volSliderPos.toInt() + 5).coerceIn(0, 100)
                    volSliderPos = targetVolume.toFloat()
                    scope.launch { kodi?.setVolume(targetVolume) }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = strings.volumeUp,
                    tint = palette.textPrimary
                )
            }
            Text(
                text = "${volSliderPos.toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary,
                modifier = Modifier.width(42.dp)
            )
        }
    }
    }
}

// ==========================================
// ZAKLADKA 2: BIBLIOTEKA MEDIOW I DODATKI
// ==========================================
// ==========================================
@Composable
fun MouseTabScreen(
    client: KdeConnectClient,
    kdeState: KdeConnectState,
    strings: UiStrings,
    palette: AppPalette,
    scrollOnRight: Boolean,
    buttonShape: MouseButtonShape,
    volumeAtTop: Boolean
) {
    val scope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    var selectedDeviceId by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(true) }
    var showOutputMenu by remember { mutableStateOf(false) }
    var keyboardMode by rememberSaveable { mutableStateOf(false) }
    var selectedSinkName by remember { mutableStateOf("") }
    val commands = remember(client) { Channel<MouseCommand>(capacity = 64) }

    LaunchedEffect(client) {
        delay(10_000)
        isSearching = false
    }

    LaunchedEffect(commands) {
        var pendingCommand: MouseCommand? = null
        while (true) {
            val command = pendingCommand ?: commands.receive()
            pendingCommand = null
            if (command is MouseCommand.Move) {
                var dx = command.dx
                var dy = command.dy
                delay(8)
                while (true) {
                    val queued = commands.tryReceive().getOrNull() ?: break
                    if (queued is MouseCommand.Move) {
                        dx += queued.dx
                        dy += queued.dy
                    } else {
                        pendingCommand = queued
                        break
                    }
                }
                if (dx != 0 || dy != 0) {
                    withContext(Dispatchers.IO) {
                        client.sendMouseCommand(MouseCommand.Move(dx, dy))
                    }
                }
            } else {
                withContext(Dispatchers.IO) { client.sendMouseCommand(command) }
            }
        }
    }

    LaunchedEffect(kdeState.devices, kdeState.connectedDeviceId, kdeState.pairedDeviceId) {
        val knownIds = kdeState.devices.map { it.id } + listOfNotNull(kdeState.connectedDeviceId)
        if (kdeState.pairedDeviceId in knownIds) {
            selectedDeviceId = kdeState.pairedDeviceId
        } else if (selectedDeviceId == null || selectedDeviceId !in knownIds) {
            selectedDeviceId = when {
                kdeState.connectedDeviceId in knownIds -> kdeState.connectedDeviceId
                else -> kdeState.devices.firstOrNull()?.id
            }
        }
    }

    val listedDevices = remember(kdeState.devices, kdeState.connectedDeviceId, kdeState.connectedDeviceName) {
        val result = kdeState.devices.toMutableList()
        val activeId = kdeState.connectedDeviceId
        if (activeId != null && result.none { it.id == activeId }) {
            result += KdeConnectDevice(activeId, kdeState.connectedDeviceName ?: activeId)
        }
        result
    }
    val selectedDevice = listedDevices.firstOrNull { it.id == selectedDeviceId }
    val connectedAndSelected = kdeState.connectedDeviceId != null &&
        kdeState.connectedDeviceId == selectedDeviceId
    val isPaired = connectedAndSelected && kdeState.pairedDeviceId == selectedDeviceId
    val defaultSink = kdeState.sinks.firstOrNull { it.isDefault }
    LaunchedEffect(kdeState.sinks) {
        if (kdeState.sinks.none { it.name == selectedSinkName }) {
            selectedSinkName = defaultSink?.name.orEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!connectedAndSelected) {
        Text(strings.kdeConnectInfo, color = palette.textSecondary)
        }
        if (!connectedAndSelected) {
            OutlinedButton(shape = buttonShapeNow(), 
                enabled = !isSearching,
                onClick = {
                    isSearching = true
                    scope.launch(Dispatchers.IO) { client.refreshDiscovery() }
                    scope.launch {
                        delay(10_000)
                        isSearching = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isSearching) strings.mouseSearching else strings.mouseFindComputers)
            }
        }

        if (!connectedAndSelected) {
            if (listedDevices.isEmpty()) {
                Text(
                    if (isSearching) strings.kdeConnectWaiting else strings.kdeConnectNoDevices,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
            } else {
                listedDevices.forEach { device ->
                    FilterChip(shape = buttonShapeNow(), 
                        selected = selectedDeviceId == device.id,
                        onClick = { selectedDeviceId = device.id },
                        label = {
                            Text(
                                device.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Laptop, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        }

        if (connectedAndSelected) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        selectedDevice?.name ?: kdeState.connectedDeviceName.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        if (isPaired) strings.kdeConnectPairedHint else strings.kdeConnectPairRequired,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
                if (isPaired) {
                    IconButton(
                        onClick = { scope.launch(Dispatchers.IO) { client.unpair() } },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = strings.mouseChangeReceiver,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (kdeState.pairedDeviceId != null) {
                            strings.kdeConnectDisconnected
                        } else {
                            strings.kdeConnectWaiting
                        },
                        color = palette.textSecondary
                    )
                    kdeState.pairedDeviceName?.let { pairedName ->
                        Text(pairedName, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    }
                }
                if (kdeState.pairedDeviceId != null) {
                    IconButton(
                        onClick = { scope.launch(Dispatchers.IO) { client.unpair() } },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = strings.mouseChangeReceiver,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }

        if (connectedAndSelected && !isPaired && kdeState.incomingPairRequest) {
            Text(strings.kdeConnectAcceptOnLaptop, color = palette.textSecondary)
            Text(strings.kdeConnectVerifyKey, color = palette.textSecondary)
            Text(
                kdeState.verificationKey?.let { "${strings.kdeConnectVerificationKey}: $it" }
                    ?: strings.kdeConnectKeyUnavailable,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(shape = buttonShapeNow(), 
                    enabled = kdeState.verificationKey != null,
                    onClick = { scope.launch(Dispatchers.IO) { client.acceptPairing() } }
                ) {
                    Text(strings.kdeConnectAccept)
                }
                OutlinedButton(shape = buttonShapeNow(), onClick = { scope.launch(Dispatchers.IO) { client.rejectPairing() } }) {
                    Text(strings.kdeConnectReject)
                }
            }
        } else if (connectedAndSelected && !isPaired && kdeState.waitingForPairing) {
            Text(strings.kdeConnectAcceptOnLaptop, color = palette.textSecondary)
            Text(strings.kdeConnectVerifyKey, color = palette.textSecondary)
            Text(
                kdeState.verificationKey?.let { "${strings.kdeConnectVerificationKey}: $it" }
                    ?: strings.kdeConnectKeyUnavailable,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )
        } else if (connectedAndSelected && !isPaired) {
            Button(shape = buttonShapeNow(), 
                enabled = selectedDeviceId != null,
                onClick = {
                    val id = selectedDeviceId ?: return@Button
                    scope.launch(Dispatchers.IO) { client.pair(id) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.mousePairAction)
            }
        }

        kdeState.error?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }

        if (isPaired) {
            if (volumeAtTop) {
                KdeConnectAudioControls(
                    client = client,
                    kdeState = kdeState,
                    selectedSinkName = selectedSinkName,
                    onSinkSelected = { selectedSinkName = it },
                    showOutputMenu = showOutputMenu,
                    onShowOutputMenuChange = { showOutputMenu = it },
                    strings = strings,
                    palette = palette
                )
            }
            if (kdeState.supportsMouse) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(shape = buttonShapeNow(), 
                        selected = !keyboardMode,
                        onClick = { keyboardMode = false },
                        label = { Text(strings.mouseTab) },
                        leadingIcon = { Icon(Icons.Default.Mouse, contentDescription = null) }
                    )
                    FilterChip(shape = buttonShapeNow(), 
                        selected = keyboardMode,
                        onClick = { keyboardMode = true },
                        label = { Text(tx(strings, "Klawiatura", "Keyboard")) },
                        leadingIcon = { Icon(Icons.Default.Keyboard, contentDescription = null) }
                    )
                }
            }
            if (kdeState.supportsMouse && keyboardMode) {
                KdeKeyboardPanel(client = client, strings = strings)
            } else if (kdeState.supportsMouse) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!scrollOnRight) {
                        MouseScrollControls(
                            strings = strings,
                            palette = palette,
                            onScroll = { commands.trySend(MouseCommand.Scroll(it)) }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(390.dp)
                            .clip(panelShape())
                            .background(palette.surfaceCard)
                            .border(1.dp, palette.borderColor, panelShape())
                            .pointerInput(selectedDeviceId, density) {
                                var fractionalDx = 0f
                                var fractionalDy = 0f
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    fractionalDx += dragAmount.x / density * 1.8f
                                    fractionalDy += dragAmount.y / density * 1.8f
                                    val dx = fractionalDx.roundToInt()
                                    val dy = fractionalDy.roundToInt()
                                    fractionalDx -= dx
                                    fractionalDy -= dy
                                    if (dx != 0 || dy != 0) commands.trySend(MouseCommand.Move(dx, dy))
                                }
                            }
                            .pointerInput(selectedDeviceId) {
                                detectTapGestures(
                                    onTap = { commands.trySend(MouseCommand.Click("left")) },
                                    onLongPress = { commands.trySend(MouseCommand.Click("right")) }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Mouse,
                                contentDescription = strings.mouseTab,
                                tint = palette.accent,
                                modifier = Modifier.size(58.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(strings.mousePadHint, color = palette.textSecondary, textAlign = TextAlign.Center)
                        }
                    }

                    if (scrollOnRight) {
                        MouseScrollControls(
                            strings = strings,
                            palette = palette,
                            onScroll = { commands.trySend(MouseCommand.Scroll(it)) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { commands.trySend(MouseCommand.Click("left")) },
                        modifier = Modifier.weight(1f).height(84.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        shape = buttonShapeNow()
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowCircleLeft,
                            contentDescription = strings.mouseLeftClick,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { commands.trySend(MouseCommand.Click("right")) },
                        modifier = Modifier.weight(1f).height(84.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        shape = buttonShapeNow()
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowCircleRight,
                            contentDescription = strings.mouseRightClick,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            } else {
                Text(strings.kdeConnectMouseUnsupported, color = palette.textSecondary)
            }

            if (!volumeAtTop) {
                KdeConnectAudioControls(
                    client = client,
                    kdeState = kdeState,
                    selectedSinkName = selectedSinkName,
                    onSinkSelected = { selectedSinkName = it },
                    showOutputMenu = showOutputMenu,
                    onShowOutputMenuChange = { showOutputMenu = it },
                    strings = strings,
                    palette = palette
                )
            }
        }
    }
}

@Composable
private fun MouseScrollControls(
    strings: UiStrings,
    palette: AppPalette,
    onScroll: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .height(390.dp)
            .clip(panelShape())
            .background(palette.surfaceCard)
            .border(1.dp, palette.borderColor, panelShape()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IconButton(onClick = { onScroll(1) }, modifier = Modifier.size(92.dp)) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = strings.mouseScrollUp,
                tint = palette.textPrimary,
                modifier = Modifier.size(58.dp)
            )
        }
        IconButton(onClick = { onScroll(-1) }, modifier = Modifier.size(92.dp)) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = strings.mouseScrollDown,
                tint = palette.textPrimary,
                modifier = Modifier.size(58.dp)
            )
        }
    }
}

@Composable
private fun KdeConnectAudioControls(
    client: KdeConnectClient,
    kdeState: KdeConnectState,
    selectedSinkName: String,
    onSinkSelected: (String) -> Unit,
    showOutputMenu: Boolean,
    onShowOutputMenuChange: (Boolean) -> Unit,
    strings: UiStrings,
    palette: AppPalette
) {
    val scope = rememberCoroutineScope()
    val selectedSink = kdeState.sinks.firstOrNull { it.name == selectedSinkName }

    HorizontalDivider()
    Text(
        kdeState.pairedDeviceName ?: strings.kdeConnectAudioTitle,
        style = MaterialTheme.typography.titleMedium,
        color = palette.accent
    )
    if (!kdeState.supportsVolume) {
        Text(strings.kdeConnectAudioUnsupported, color = palette.textSecondary)
    } else if (kdeState.sinks.isEmpty()) {
        Text(strings.kdeConnectNoOutputs, color = palette.textSecondary)
    } else if (selectedSink != null) {
        Box {
            TextButton(shape = buttonShapeNow(), onClick = { onShowOutputMenuChange(true) }) {
                Icon(Icons.Default.Speaker, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    selectedSink.description.ifBlank { selectedSink.name },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(
                expanded = showOutputMenu,
                onDismissRequest = { onShowOutputMenuChange(false) }
            ) {
                kdeState.sinks.forEach { sink ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                sink.description.ifBlank { sink.name },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        onClick = {
                            onSinkSelected(sink.name)
                            onShowOutputMenuChange(false)
                        }
                    )
                }
            }
        }
        var volumeSlider by remember(selectedSink.name, selectedSink.volume, selectedSink.maxVolume) {
            mutableFloatStateOf(
                (selectedSink.volume.toFloat() / selectedSink.maxVolume.coerceAtLeast(1))
                    .coerceIn(0f, 1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    scope.launch(Dispatchers.IO) { client.setMuted(selectedSink, !selectedSink.muted) }
                }
            ) {
                Icon(
                    imageVector = if (selectedSink.muted) {
                        Icons.AutoMirrored.Filled.VolumeOff
                    } else {
                        Icons.AutoMirrored.Filled.VolumeUp
                    },
                    contentDescription = strings.kdeConnectMute,
                    tint = if (selectedSink.muted) Color(0xFFF44336) else palette.accent
                )
            }
            IconButton(
                onClick = {
                    val step = (selectedSink.maxVolume * 0.05f).roundToInt().coerceAtLeast(1)
                    val volume = (volumeSlider * selectedSink.maxVolume).roundToInt() - step
                    volumeSlider = volume.coerceIn(0, selectedSink.maxVolume).toFloat() /
                        selectedSink.maxVolume.coerceAtLeast(1)
                    scope.launch(Dispatchers.IO) { client.setVolume(selectedSink, volume) }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                    contentDescription = strings.kdeConnectVolumeDown,
                    tint = palette.textPrimary
                )
            }
            Slider(
                value = volumeSlider,
                onValueChange = { volumeSlider = it },
                onValueChangeFinished = {
                    val volume = (volumeSlider * selectedSink.maxVolume).roundToInt()
                    scope.launch(Dispatchers.IO) { client.setVolume(selectedSink, volume) }
                },
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val step = (selectedSink.maxVolume * 0.05f).roundToInt().coerceAtLeast(1)
                    val volume = (volumeSlider * selectedSink.maxVolume).roundToInt() + step
                    volumeSlider = volume.coerceIn(0, selectedSink.maxVolume).toFloat() /
                        selectedSink.maxVolume.coerceAtLeast(1)
                    scope.launch(Dispatchers.IO) { client.setVolume(selectedSink, volume) }
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = strings.kdeConnectVolumeUp,
                    tint = palette.textPrimary
                )
            }
            Text(
                "${(volumeSlider * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary,
                modifier = Modifier.width(42.dp)
            )
        }
    }
}

@Composable
fun SystemToolsTabScreen(
    kodi: KodiClient?,
    kde: KdeConnectClient,
    deviceName: String?,
    strings: UiStrings,
    palette: AppPalette,
    onHaptic: () -> Unit
) {
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(strings.libraryAndPlayback, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.accent)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(strings.scanLibrary, Icons.Default.Refresh, Modifier.weight(1f), palette = palette) {
                onHaptic(); scope.launch { kodi?.scanAllLibraries() }
            }
            ActionTile(strings.cleanLibrary, Icons.Default.CleaningServices, Modifier.weight(1f), palette = palette) {
                onHaptic(); scope.launch { kodi?.cleanAllLibraries() }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(strings.toggleSubtitles, Icons.Default.Subtitles, Modifier.weight(1f), palette = palette) {
                onHaptic(); scope.launch { kodi?.toggleSubtitles() }
            }
            ActionTile(strings.codecInfo, Icons.Default.BugReport, Modifier.weight(1f), palette = palette) {
                onHaptic(); scope.launch { kodi?.showCodec() }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(strings.powerAndKodi, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.accent)

        var confirmQuit by remember { mutableStateOf(false) }
        if (confirmQuit) {
            AlertDialog(
                shape = panelShape(),
                onDismissRequest = { confirmQuit = false },
                title = { Text(strings.quitKodi, color = palette.accent) },
                text = { Text(tx(strings, "Na pewno zamknąć Kodi?", "Close Kodi now?")) },
                confirmButton = {
                    TextButton(shape = buttonShapeNow(), onClick = { confirmQuit = false; scope.launch { kodi?.quitKodi() } }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(shape = buttonShapeNow(), onClick = { confirmQuit = false }) { Text(strings.cancel) }
                }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(strings.quitKodi, Icons.Default.ExitToApp, Modifier.weight(1f), palette = palette) {
                onHaptic(); confirmQuit = true
            }
            ActionTile(strings.rebootDevice, Icons.Default.RestartAlt, Modifier.weight(1f), palette = palette) {
                onHaptic(); scope.launch { kodi?.rebootSystem() }
            }
        }

        PowerRow(kodi = kodi, kde = kde, deviceName = deviceName, strings = strings, palette = palette, onHaptic = onHaptic)

        WakeOnLanSection(strings = strings, palette = palette, onHaptic = onHaptic)
    }
}

@Composable
fun ActionTile(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    palette: AppPalette,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(76.dp),
        shape = buttonShapeNow(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        colors = if (danger) {
            ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFC62828), contentColor = Color.White)
        } else {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = palette.surfaceCard,
                contentColor = palette.textPrimary
            )
        }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProButton(
    icon: ImageVector,
    desc: String,
    highlight: Boolean = false,
    palette: AppPalette,
    onClick: () -> Unit
) {
    if (highlight) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(56.dp),
            shape = buttonShapeNow(),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = palette.accent,
                contentColor = if (palette.isLight || palette.accent == Color.White) Color.Black else Color.White
            )
        ) {
            Icon(icon, contentDescription = desc)
        }
    } else {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = palette.surfaceCard,
                contentColor = palette.textPrimary
            )
        ) {
            Icon(icon, contentDescription = desc)
        }
    }
}

@Composable
fun SettingsDialog(
    ip: String,
    port: String,
    password: String,
    username: String,
    palette: AppPalette,
    strings: UiStrings,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var draftIp by remember { mutableStateOf(ip) }
    var draftPort by remember { mutableStateOf(port) }
    var draftPass by remember { mutableStateOf(password) }
    var draftUser by remember { mutableStateOf(username) }

    AlertDialog(shape = panelShape(), modifier = Modifier.fillMaxWidth(0.95f), properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), 
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text(strings.connectionSettings, color = palette.textPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draftIp,
                    onValueChange = { draftIp = it },
                    label = { Text(strings.ipHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draftPort,
                    onValueChange = { draftPort = it },
                    label = { Text(strings.portHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draftUser,
                    onValueChange = { draftUser = it },
                    label = { Text(tx(strings, "Nazwa użytkownika", "Username")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draftPass,
                    onValueChange = { draftPass = it },
                    label = { Text(strings.passwordHint) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(shape = buttonShapeNow(), 
                enabled = draftIp.trim().isNotEmpty() &&
                    draftPort.trim().isNotEmpty(),
                onClick = { onSave(draftIp, draftPort, draftUser, draftPass) }
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(shape = buttonShapeNow(), onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsDialog(
    language: AppLanguage,
    themeMode: AppThemeMode,
    accentColor: AppAccentColor,
    mouseScrollOnRight: Boolean,
    mouseButtonShape: MouseButtonShape,
    mouseVolumeAtTop: Boolean,
    palette: AppPalette,
    strings: UiStrings,
    onDismiss: () -> Unit,
    onSave: (AppLanguage, AppThemeMode, AppAccentColor, Boolean, MouseButtonShape, Boolean) -> Unit
) {
    var draftLang by remember { mutableStateOf(language) }
    var draftTheme by remember { mutableStateOf(themeMode) }
    var draftAccent by remember { mutableStateOf(accentColor) }
    var draftScrollOnRight by remember { mutableStateOf(mouseScrollOnRight) }
    var draftButtonShape by remember { mutableStateOf(mouseButtonShape) }
    var draftVolumeAtTop by remember { mutableStateOf(mouseVolumeAtTop) }
    var langMenuExpanded by remember { mutableStateOf(false) }
    var selectedSection by remember { mutableStateOf<SettingsSection?>(null) }

    val sectionTitle = when (selectedSection) {
        SettingsSection.LANGUAGE -> strings.settingsLanguage
        SettingsSection.THEME -> strings.settingsTheme
        SettingsSection.MOUSE -> strings.settingsMouse
        SettingsSection.BUTTONS -> tx(strings, "Przyciski", "Buttons")
        null -> strings.settings
    }

    AlertDialog(shape = panelShape(), modifier = Modifier.fillMaxWidth(0.95f), properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), 
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedSection != null) {
                    IconButton(onClick = { selectedSection = null }) {
                        Icon(Icons.Default.KeyboardArrowLeft, contentDescription = strings.settings)
                    }
                }
                Text(sectionTitle, color = palette.accent)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.7f).dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (selectedSection) {
                    null -> {
                        val collator = java.text.Collator.getInstance(java.util.Locale.getDefault())
                        listOf(
                            Triple(strings.settingsLanguage, draftLang.nativeName, SettingsSection.LANGUAGE),
                            Triple(strings.settingsTheme, strings.themeName(draftTheme), SettingsSection.THEME),
                            Triple(strings.settingsMouse, if (draftScrollOnRight) strings.right else strings.left, SettingsSection.MOUSE),
                            Triple(tx(strings, "Przyciski", "Buttons"), shapeName(strings, draftButtonShape), SettingsSection.BUTTONS)
                        ).sortedWith { x, y -> collator.compare(x.first, y.first) }.forEach { (title, value, section) ->
                            SettingsCategoryRow(title, value, palette) { selectedSection = section }
                        }
                    }

                    SettingsSection.BUTTONS -> {
                        MouseButtonShape.entries.forEach { shape ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { draftButtonShape = shape },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = draftButtonShape == shape,
                                    onClick = { draftButtonShape = shape }
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 28.dp)
                                        .clip(shape.toComposeShape())
                                        .background(palette.surfaceCard)
                                        .border(1.dp, palette.borderColor, shape.toComposeShape())
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    when (shape) {
                                        MouseButtonShape.Rounded -> strings.mouseShapeRounded
                                        MouseButtonShape.Pill -> strings.mouseShapePill
                                        MouseButtonShape.Square -> strings.mouseShapeSquare
                                    },
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }

                    SettingsSection.LANGUAGE -> {
                        ExposedDropdownMenuBox(
                            expanded = langMenuExpanded,
                            onExpandedChange = { langMenuExpanded = !langMenuExpanded }
                        ) {
                            OutlinedTextField(
                                value = "${draftLang.nativeName} (${draftLang.code.uppercase()})",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(strings.languageLabel) },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = langMenuExpanded)
                                },
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth(),
                                singleLine = true
                            )
                            ExposedDropdownMenu(
                                expanded = langMenuExpanded,
                                onDismissRequest = { langMenuExpanded = false }
                            ) {
                                AppLanguage.entries.sortedBy { it.nativeName }.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text("${option.nativeName} (${option.code.uppercase()})") },
                                        onClick = {
                                            draftLang = option
                                            langMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    SettingsSection.THEME -> {
                        Text(
                            text = strings.themeModeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppThemeMode.entries.take(2).forEach { mode ->
                                FilterChip(shape = buttonShapeNow(), 
                                    selected = draftTheme == mode,
                                    onClick = { draftTheme = mode },
                                    label = {
                                        Text(strings.themeName(mode), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppThemeMode.entries.drop(2).forEach { mode ->
                                FilterChip(shape = buttonShapeNow(), 
                                    selected = draftTheme == mode,
                                    onClick = { draftTheme = mode },
                                    label = {
                                        Text(strings.themeName(mode), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (draftTheme != AppThemeMode.BW) {
                            Text(
                                text = "${strings.accentColorLabel}: ${strings.accentName(draftAccent)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppAccentColor.entries.forEach { colorOption ->
                                    val isSelected = draftAccent == colorOption
                                    val swatch = Color(colorOption.hex)
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                            .border(
                                                width = if (isSelected) 3.dp else 1.dp,
                                                color = if (isSelected) palette.textPrimary else palette.borderColor,
                                                shape = CircleShape
                                            )
                                            .clickable { draftAccent = colorOption },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = strings.accentName(colorOption),
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsSection.MOUSE -> {
                        Text(
                            strings.mouseScrollSide,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accent
                        )
                        listOf(false, true).forEach { onRight ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { draftScrollOnRight = onRight },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = draftScrollOnRight == onRight,
                                    onClick = { draftScrollOnRight = onRight }
                                )
                                Text(
                                    if (onRight) strings.mouseScrollRightSide else strings.mouseScrollLeftSide,
                                    color = palette.textPrimary
                                )
                            }
                        }

                        Text(
                            strings.mouseVolumePosition,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accent
                        )
                        listOf(false, true).forEach { atTop ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { draftVolumeAtTop = atTop },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = draftVolumeAtTop == atTop,
                                    onClick = { draftVolumeAtTop = atTop }
                                )
                                Text(
                                    if (atTop) strings.mousePositionTop else strings.mousePositionBottom,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (selectedSection == null) {
                TextButton(shape = buttonShapeNow(), onClick = onDismiss) { Text(strings.close) }
            } else {
                Button(shape = buttonShapeNow(), 
                    onClick = {
                        onSave(
                            draftLang,
                            draftTheme,
                            draftAccent,
                            draftScrollOnRight,
                            draftButtonShape,
                            draftVolumeAtTop
                        )
                        selectedSection = null
                    }
                ) {
                    Text(strings.save)
                }
            }
        },
        dismissButton = {
            if (selectedSection != null) {
                TextButton(shape = buttonShapeNow(), onClick = { selectedSection = null }) { Text(strings.cancel) }
            }
        }
    )
}

private enum class SettingsSection {
    LANGUAGE,
    THEME,
    MOUSE, BUTTONS
}

@Composable
private fun SettingsCategoryRow(
    title: String,
    summary: String,
    palette: AppPalette,
    onClick: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                Text(summary, color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Icon(
                Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textSecondary
            )
        }
        HorizontalDivider(color = palette.dividerColor)
    }
}

@Composable
fun AboutDialog(
    strings: UiStrings,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onOpenLicense: () -> Unit
) {
    AlertDialog(shape = panelShape(), modifier = Modifier.fillMaxWidth(0.95f), properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), 
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text(strings.about, color = palette.textPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("HostDeck", style = MaterialTheme.typography.titleMedium, color = palette.accent)
                Text("${strings.versionLabel}: 1.1.1", color = palette.textSecondary)
                Text(strings.changelog, style = MaterialTheme.typography.titleSmall, color = palette.accent)
                Text(
                    tx(
                        strings,
                        "• Klawiatura sparowanego urządzenia przez KDE Connect\n• Cała biblioteka Kodi i telewizja\n• Wake on LAN\n• Przesuwanie między ekranami\n• Wybrany kształt przycisków w całej aplikacji\n• Hasło Kodi szyfrowane\n• Język zgodny z systemem",
                        "• Keyboard for the paired device through KDE Connect\n• Full Kodi library and TV\n• Wake on LAN\n• Swipe between screens\n• Chosen button shape across the app\n• Encrypted Kodi password\n• Follows the system language"
                    ),
                    color = palette.textSecondary
                )
                Text(strings.warrantyDisclaimer, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                TextButton(shape = buttonShapeNow(), onClick = onOpenLicense) {
                    Text(strings.license)
                }
            }
        },
        confirmButton = {
            TextButton(shape = buttonShapeNow(), onClick = onDismiss) { Text(strings.close) }
        }
    )
}

@Composable
fun LicenseDialog(
    text: String,
    strings: UiStrings,
    palette: AppPalette,
    onDismiss: () -> Unit
) {
    AlertDialog(shape = panelShape(), modifier = Modifier.fillMaxWidth(0.95f), properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), 
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text(strings.license, color = palette.textPrimary) },
        text = {
            Text(
                text = text,
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        },
        confirmButton = {
            TextButton(shape = buttonShapeNow(), onClick = onDismiss) { Text(strings.close) }
        }
    )
}

@Composable
fun KeyboardAndStreamDialog(
    strings: UiStrings,
    palette: AppPalette,
    onDismiss: () -> Unit,
    onSendText: (String) -> Unit,
    onPlayUrl: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var streamUrl by remember { mutableStateOf("") }

    AlertDialog(shape = panelShape(), modifier = Modifier.fillMaxWidth(0.95f), properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false), 
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = { Text(strings.keyboardAndStream, color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(strings.searchTextHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(shape = buttonShapeNow(), 
                    onClick = { if (text.isNotBlank()) { onSendText(text); text = ""; onDismiss() } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.sendText)
                }

                HorizontalDivider(color = palette.dividerColor)

                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text(strings.streamUrlHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(shape = buttonShapeNow(), 
                    onClick = { if (streamUrl.isNotBlank()) { onPlayUrl(streamUrl); streamUrl = ""; onDismiss() } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.playLinkInKodi)
                }
            }
        },
        confirmButton = {
            TextButton(shape = buttonShapeNow(), onClick = onDismiss) { Text(strings.close) }
        }
    )
}

fun formatSeconds(sec: Int): String {
    if (sec <= 0) return "00:00"
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

var appButtonShape by mutableStateOf(MouseButtonShape.Rounded)

fun buttonShapeNow(): Shape = appButtonShape.toComposeShape()

/** Duze okna i karty: ten sam styl, ale bez pelnego kola. */
fun panelShape(): Shape = when (appButtonShape) {
    MouseButtonShape.Rounded -> RoundedCornerShape(16.dp)
    MouseButtonShape.Pill -> RoundedCornerShape(28.dp)
    MouseButtonShape.Square -> RectangleShape
}

private fun shapeName(strings: UiStrings, shape: MouseButtonShape): String = when (shape) {
    MouseButtonShape.Rounded -> strings.mouseShapeRounded
    MouseButtonShape.Pill -> strings.mouseShapePill
    MouseButtonShape.Square -> strings.mouseShapeSquare
}
