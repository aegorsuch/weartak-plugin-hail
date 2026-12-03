package com.weartak.plugin.hail

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import androidx.wear.compose.material.dialog.Dialog
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.concurrent.thread

@Composable
internal fun WearTAKCIVTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        content = content
    )
}

@Composable
internal fun WearTakCivScreenDimensions(
    columnContent: @Composable () -> Unit,
    rowContent: @Composable () -> Unit,
    text: String,
    headerIcon: (@Composable () -> Unit)? = null,
) {
    WearTAKCIVTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colors.background)
                .padding(bottom = 16.dp, top = 15.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f)
                    .align(Alignment.TopCenter)
                    .padding(bottom = 30.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (headerIcon != null) {
                    headerIcon()
                }
                Text(
                    text = text,
                    fontSize = if (text.length < 20) 15.sp else 13.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(vertical = 6.dp, horizontal = 20.dp)
                        .align(Alignment.CenterHorizontally)
                )
                columnContent()
            }
            Row(modifier = Modifier.align(Alignment.BottomCenter)) {
                rowContent()
            }
        }
    }
}

@Composable
internal fun HailTitleText(text: String, canChangeColor: Boolean, status: HailLicensing.State?) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 15.dp, bottom = 5.dp),
        textAlign = TextAlign.Center,
        color = if (canChangeColor) {
            when (status) {
                HailLicensing.State.SOFT_EXPIRED -> Color.Yellow
                HailLicensing.State.EXPIRED -> Color.Red
                else -> Color.White
            }
        } else Color.White
    )
}

@Composable
internal fun HailDataText(text: String, canChangeColor: Boolean, status: HailLicensing.State?) {
    Text(
        text = text,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        color = if (canChangeColor) {
            when (status) {
                HailLicensing.State.SOFT_EXPIRED -> Color.Yellow
                HailLicensing.State.EXPIRED -> Color.Red
                else -> Color.White
            }
        } else Color.White
    )
}

@Composable
internal fun hailLicenseStatusTextFromString(status: HailLicensing.State?): String {
    return when (status) {
        HailLicensing.State.VALID -> "License Valid"
        HailLicensing.State.CHECKING -> "Checking License"
        HailLicensing.State.SOFT_EXPIRED -> "Expiring Soon"
        HailLicensing.State.EXPIRED -> "License Expired"
        HailLicensing.State.INVALID -> "License Invalid"
        HailLicensing.State.NOT_CHECKED -> "Not Checked"
        HailLicensing.State.NOT_READY -> "Not Ready"
        else -> stringResource(R.string.error)
    }
}

private data class FormattedDate(val displayDate: String, val daysDisplay: String?)

private fun formatServerDate(serverDateString: String?): FormattedDate? {
    if (serverDateString.isNullOrBlank() || serverDateString == "null") return null
    return try {
        val parser = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.ENGLISH)
        val parsedDate = parser.parse(serverDateString) ?: return null
        val localDate = parsedDate.toInstant()
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val displayDate = localDate.format(DateTimeFormatter.ofPattern("M/d/yyyy"))
        val today = LocalDate.now()
        val daysDiff = ChronoUnit.DAYS.between(today, localDate)
        FormattedDate(displayDate, "$daysDiff Days")
    } catch (_: Exception) {
        FormattedDate(serverDateString, null)
    }
}

@Composable
internal fun DateDisplay(serverDateString: String?, status: HailLicensing.State?) {
    val formatted = formatServerDate(serverDateString)
    if (formatted != null) {
        HailDataText(text = formatted.displayDate, canChangeColor = true, status = status)
        if (status != HailLicensing.State.EXPIRED && formatted.daysDisplay != null) {
            HailDataText(text = formatted.daysDisplay, canChangeColor = true, status = status)
        }
    } else {
        HailDataText(text = stringResource(R.string.error), canChangeColor = true, status = status)
    }
}

@Composable
internal fun BackButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.size(height = 35.dp, width = 65.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Gray,
            contentColor = Color.Red
        ),
    ) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "Go back",
        )
    }
}

@Composable
internal fun LoadingDialog(
    shouldShowDialog: MutableState<Boolean>,
    secondaryText: String
) {
    if (shouldShowDialog.value) {
        Dialog(
            showDialog = shouldShowDialog.value,
            onDismissRequest = { shouldShowDialog.value = false }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = secondaryText,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DataMetricsChip(
    route: String,
    title: String,
    nameSecondary: String,
    navController: NavController,
) {
    Chip(
        onClick = { navController.navigate(route) },
        enabled = true,
        label = { Text(text = title) },
        secondaryLabel = {
            Text(text = nameSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        colors = ChipDefaults.chipColors(
            backgroundColor = Color.DarkGray,
            contentColor = Color.White,
            secondaryContentColor = Color.LightGray
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
    )
}

@Composable
internal fun SettingSwitchToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    appIcon: @Composable () -> Unit,
    title: String,
    description: String,
) {
    ToggleChip(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp),
        label = { Text(title) },
        secondaryLabel = {
            Text(description, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        appIcon = { appIcon() },
        checked = checked,
        colors = ToggleChipDefaults.toggleChipColors(
            checkedStartBackgroundColor = MaterialTheme.colors.surface,
            checkedEndBackgroundColor = MaterialTheme.colors.surface,
            uncheckedStartBackgroundColor = MaterialTheme.colors.surface,
            uncheckedEndBackgroundColor = MaterialTheme.colors.surface,
        ),
        toggleControl = {
            Switch(
                checked = checked,
                enabled = true,
                modifier = Modifier.semantics {
                    this.contentDescription = if (checked) "On" else "Off"
                }
            )
        },
        onCheckedChange = onCheckedChange
    )
}

@Composable
internal fun SettingsScreen(
    navController: NavController,
    snapshot: HailRuntime.Snapshot,
    onToggleEnabled: (Boolean) -> Unit,
) {
    WearTakCivScreenDimensions(
        headerIcon = {
            Image(
                painter = painterResource(id = R.drawable.hail_icon),
                contentDescription = "HAIL",
                modifier = Modifier
                    .size(28.dp)
                    .padding(bottom = 4.dp),
            )
        },
        columnContent = {
            SettingSwitchToggle(
                checked = snapshot.enabled,
                onCheckedChange = onToggleEnabled,
                appIcon = {
                    Image(
                        painter = painterResource(id = R.drawable.hail_icon),
                        contentDescription = "HAIL",
                        modifier = Modifier.size(20.dp),
                    )
                },
                title = "HAIL",
                description = stringResource(R.string.service_on_off)
            )

            if (snapshot.enabled) {
                DataMetricsChip(
                    route = if (snapshot.licenseState == HailLicensing.State.INVALID) {
                        "hail_pairing_screen"
                    } else {
                        "hail_setting_screen"
                    },
                    title = "HAIL Settings",
                    nameSecondary = hailLicenseStatusTextFromString(snapshot.licenseState),
                    navController = navController
                )
            }

            if (snapshot.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = snapshot.message,
                    textAlign = TextAlign.Center,
                    fontSize = 11.sp,
                    color = Color.LightGray,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        },
        rowContent = {},
        text = "HAIL"
    )
}

@Composable
internal fun HailSetting(
    navController: NavController,
    snapshot: HailRuntime.Snapshot,
    onBack: () -> Unit = {
        navController.navigate("settings_screen") {
            popUpTo("settings_screen") { inclusive = true }
        }
    }
) {
    val info = snapshot.licenseInfo
    val hailLicenseState = snapshot.licenseState

    WearTakCivScreenDimensions(
        headerIcon = {
            Image(
                painter = painterResource(id = R.drawable.hail_icon),
                contentDescription = "HAIL",
                modifier = Modifier
                    .size(28.dp)
                    .padding(bottom = 4.dp),
            )
        },
        columnContent = {
            Text(
                text = "Status:",
                modifier = Modifier.padding(bottom = 5.dp),
                textAlign = TextAlign.Center,
                color = when (hailLicenseState) {
                    HailLicensing.State.SOFT_EXPIRED -> Color.Yellow
                    HailLicensing.State.EXPIRED -> Color.Red
                    else -> Color.White
                }
            )

            HailDataText(hailLicenseStatusTextFromString(hailLicenseState), true, hailLicenseState)

            if (hailLicenseState == HailLicensing.State.EXPIRED || hailLicenseState == HailLicensing.State.SOFT_EXPIRED) {
                Text(
                    text = if (hailLicenseState == HailLicensing.State.EXPIRED) {
                        "Contact support to renew license"
                    } else {
                        "Contact support to extend license"
                    },
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp
                )
            }
            HailTitleText(
                if (hailLicenseState == HailLicensing.State.EXPIRED) "License Expired:" else "License Expires:",
                true,
                hailLicenseState
            )
            DateDisplay(info?.expirationDate, hailLicenseState)

            HailTitleText("Account Number:", false, hailLicenseState)
            HailDataText(info?.accountNumber ?: "null", false, hailLicenseState)

            HailTitleText("License Identification:", false, hailLicenseState)
            HailDataText(info?.licenseId ?: "null", false, hailLicenseState)

            HailTitleText("Device Identification:", false, hailLicenseState)
            HailDataText(info?.deviceId ?: "null", false, hailLicenseState)

            Spacer(modifier = Modifier.height(16.dp))
        },
        rowContent = {
            BackButton(onClick = onBack)
        },
        text = "HAIL Settings"
    )
}

@Composable
internal fun InvalidHailScreen(
    navController: NavController,
    snapshot: HailRuntime.Snapshot,
    onRegister: () -> Unit,
    onDismiss: () -> Unit = {
        navController.navigate("settings_screen") {
            popUpTo("settings_screen") { inclusive = true }
        }
    }
) {
    val hailLicenseState = snapshot.licenseState
    val showLoadingDialog = remember { mutableStateOf(false) }

    LaunchedEffect(hailLicenseState) {
        when (hailLicenseState) {
            HailLicensing.State.CHECKING -> showLoadingDialog.value = true
            HailLicensing.State.INVALID -> showLoadingDialog.value = false
            HailLicensing.State.VALID,
            HailLicensing.State.SOFT_EXPIRED -> {
                showLoadingDialog.value = false
                navController.navigate("hail_setting_screen") {
                    popUpTo("settings_screen") { inclusive = true }
                }
            }
            HailLicensing.State.EXPIRED -> showLoadingDialog.value = false
            else -> {}
        }
    }

    WearTAKCIVTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colors.background)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Activate Hail",
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(vertical = 10.dp, horizontal = 20.dp)
                    .align(Alignment.CenterHorizontally)
            )
            Text(
                text = "Pairing Code:",
                textAlign = TextAlign.Center,
            )
            Text(
                text = snapshot.pairingCode ?: "---",
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                fontSize = 25.sp,
                modifier = Modifier
                    .padding(vertical = 7.dp)
                    .align(Alignment.CenterHorizontally)
            )
            Text(
                text = "Enter the code on your HAIL license portal, then press Register below",
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 14.sp,
            )
            Spacer(modifier = Modifier.size(5.dp))
            Row(
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Button(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Gray,
                    )
                ) {
                    Text(
                        text = stringResource(R.string.dismiss),
                    )
                }

                Spacer(modifier = Modifier.size(10.dp))

                Button(
                    onClick = {
                        showLoadingDialog.value = true
                        onRegister()
                    },
                    contentPadding = PaddingValues(10.dp),
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colors.primary),
                ) {
                    Text(
                        text = "Register",
                        color = Color.Black
                    )
                }
            }
        }
        LoadingDialog(shouldShowDialog = showLoadingDialog, secondaryText = "Checking License Status")
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var runtime: HailRuntime

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        runtime = HailRuntime.get(this)

        setContent {
            val snapshotState = remember { mutableStateOf(runtime.snapshot()) }
            DisposableEffect(runtime) {
                val observer: (HailRuntime.Snapshot) -> Unit = { value ->
                    runOnUiThread { snapshotState.value = value }
                }
                runtime.addObserver(observer)
                onDispose { runtime.removeObserver(observer) }
            }

            val snapshot = snapshotState.value
            val navController = rememberSwipeDismissableNavController()

            WearTAKCIVTheme {
                SwipeDismissableNavHost(
                    navController = navController,
                    startDestination = "settings_screen"
                ) {
                    composable("settings_screen") {
                        SettingsScreen(
                            navController = navController,
                            snapshot = snapshot,
                            onToggleEnabled = { enabled ->
                                thread(name = "hail-setting") {
                                    val saved = runtime.setEnabled(enabled)
                                    if (!saved) {
                                        runOnUiThread {
                                            Toast.makeText(
                                                this@MainActivity,
                                                R.string.hail_save_failed,
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }
                        )
                    }
                    composable("hail_setting_screen") {
                        HailSetting(
                            navController = navController,
                            snapshot = snapshot,
                            onBack = {
                                navController.navigate("settings_screen") {
                                    popUpTo("settings_screen") { inclusive = true }
                                }
                            }
                        )
                    }
                    composable("hail_pairing_screen") {
                        LaunchedEffect(Unit) {
                            if (snapshot.pairingCode == null) {
                                runtime.requestPairingCode()
                            }
                        }
                        InvalidHailScreen(
                            navController = navController,
                            snapshot = snapshot,
                            onRegister = {
                                runtime.refreshLicense()
                            },
                            onDismiss = {
                                navController.navigate("settings_screen") {
                                    popUpTo("settings_screen") { inclusive = true }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
