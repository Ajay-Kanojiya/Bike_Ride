package com.bikeride.feature.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.datastore.AppPreferencesRepository
import com.bikeride.core.datastore.RideSettings
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.RiderAvatar
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.designsystem.parseHexColor
import com.bikeride.core.model.AppearanceMode
import com.bikeride.core.model.MapLayer
import androidx.compose.material.icons.filled.Layers
import com.bikeride.core.model.KycAccessStatus
import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.RideNotification
import com.bikeride.core.model.SpeedUnit
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Immutable
data class SettingsUiState(
    val kycStatus: KycAccessStatus? = null,
    val notifications: List<RideNotification> = emptyList(),
    val myName: String = "",
    val markerIcon: MarkerIcon = MarkerIcon.MOTORBIKE,
    val markerColorHex: String = MarkerIcon.DEFAULT_COLOR_HEX,
    val rideSettings: RideSettings = RideSettings(),
    val message: String? = null,
    val isLoading: Boolean = true,
)

sealed interface SettingsIntent {
    data object Load : SettingsIntent
    data object SignOut : SettingsIntent
    data class SelectMarkerIcon(val icon: MarkerIcon) : SettingsIntent
    data class SelectMarkerColor(val hex: String) : SettingsIntent
    data class SetVoiceGuidance(val enabled: Boolean) : SettingsIntent
    data class SetSpeedUnit(val unit: SpeedUnit) : SettingsIntent
    data class SetAppearance(val mode: AppearanceMode) : SettingsIntent
    data class SetMapLayer(val layer: MapLayer) : SettingsIntent
    data object DismissMessage : SettingsIntent
}

sealed interface SettingsEffect {
    data object SignedOut : SettingsEffect
}

class SettingsViewModel(
    private val api: BikeRideApi,
    private val authService: AuthService,
    private val preferences: AppPreferencesRepository,
) : MviViewModel<SettingsUiState, SettingsIntent, SettingsEffect>(SettingsUiState()) {

    init {
        onIntent(SettingsIntent.Load)
        viewModelScope.launch {
            preferences.rideSettings.collect { settings -> updateState { it.copy(rideSettings = settings) } }
        }
    }

    override fun onIntent(intent: SettingsIntent) {
        when (intent) {
            SettingsIntent.Load -> {
                viewModelScope.launch {
                    val kyc = (api.getKycStatus() as? AppResult.Success)?.data
                    val alerts = (api.getNotifications() as? AppResult.Success)?.data.orEmpty()
                    val me = (api.getMyProfile() as? AppResult.Success)?.data
                    updateState {
                        it.copy(
                            kycStatus = kyc,
                            notifications = alerts,
                            myName = me?.fullName.orEmpty(),
                            markerIcon = me?.markerIcon ?: it.markerIcon,
                            markerColorHex = me?.markerColorHex ?: it.markerColorHex,
                            isLoading = false,
                        )
                    }
                }
            }
            SettingsIntent.SignOut -> {
                viewModelScope.launch {
                    authService.signOut()
                    sendEffect(SettingsEffect.SignedOut)
                }
            }
            is SettingsIntent.SelectMarkerIcon -> saveMarker(intent.icon, currentState.markerColorHex)
            is SettingsIntent.SelectMarkerColor -> saveMarker(currentState.markerIcon, intent.hex)
            is SettingsIntent.SetVoiceGuidance -> viewModelScope.launch { preferences.setVoiceGuidanceEnabled(intent.enabled) }
            is SettingsIntent.SetSpeedUnit -> viewModelScope.launch { preferences.setSpeedUnit(intent.unit) }
            is SettingsIntent.SetAppearance -> viewModelScope.launch { preferences.setAppearance(intent.mode) }
            is SettingsIntent.SetMapLayer -> viewModelScope.launch { preferences.setMapLayer(intent.layer) }
            SettingsIntent.DismissMessage -> updateState { it.copy(message = null) }
        }
    }

    /** Optimistically updates the marker, then persists it server-side so the whole group sees it. */
    private fun saveMarker(icon: MarkerIcon, colorHex: String) {
        val previousIcon = currentState.markerIcon
        val previousColor = currentState.markerColorHex
        updateState { it.copy(markerIcon = icon, markerColorHex = colorHex) }
        viewModelScope.launch {
            when (val res = api.updateMapPreferences(icon, colorHex)) {
                is AppResult.Success -> updateState {
                    it.copy(markerIcon = res.data.markerIcon, markerColorHex = res.data.markerColorHex)
                }
                is AppResult.Error -> updateState {
                    it.copy(markerIcon = previousIcon, markerColorHex = previousColor, message = res.error.message)
                }
            }
        }
    }
}


@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    onOpenKyc: () -> Unit,
    onSignedOut: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { if (it is SettingsEffect.SignedOut) onSignedOut() }
    }
    SettingsScreen(
        state = state,
        showBackButton = showBackButton,
        onBack = onBack,
        onOpenKyc = onOpenKyc,
        onIntent = viewModel::onIntent,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenKyc: () -> Unit,
    onIntent: (SettingsIntent) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Settings",
                onBack = if (showBackButton) onBack else null,
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) { layout ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp),
                    contentPadding = PaddingValues(
                        start = layout.horizontalPadding,
                        end = layout.horizontalPadding,
                        top = 8.dp,
                        bottom = 24.dp,
                    ),
                ) {
                    item(key = "account_header", contentType = "header") {
                        SectionHeader("Account & verification")
                    }
                    item(key = "account_group", contentType = "group") {
                        SettingsGroup {
                            KycRow(kycStatus = state.kycStatus, onClick = onOpenKyc)
                        }
                    }

                    item(key = "riding_header", contentType = "header") {
                        SectionHeader("Riding & map")
                    }
                    item(key = "riding_group", contentType = "group") {
                        SettingsGroup {
                            RidingAndMapRows(state = state, onIntent = onIntent)
                        }
                    }

                    alertItems(state.notifications)

                    item(key = "sign_out", contentType = "action") {
                        OutlinedButton(
                            onClick = { onIntent(SettingsIntent.SignOut) },
                            shape = PillShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp)
                                .heightIn(min = 44.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Text("Sign out", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.alertItems(notifications: List<RideNotification>) {
    item(key = "alerts_header", contentType = "header") {
        SectionHeader("Recent alerts")
    }
    if (notifications.isEmpty()) {
        item(key = "alerts_empty", contentType = "group") {
            SettingsGroup {
                SettingRow(
                    title = "You're all caught up",
                    subtitle = "Join requests and cancellation alerts appear here",
                    icon = { RowIcon(Icons.Default.NotificationsNone) },
                )
            }
        }
    } else {
        itemsIndexed(notifications, key = { _, alert -> alert.id }, contentType = { _, _ -> "alert" }) { index, alert ->
            Surface(
                shape = groupItemShape(index, notifications.size),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    SettingRow(
                        title = alert.title,
                        subtitle = alert.body,
                        icon = { RowIcon(Icons.Default.Notifications) },
                    )
                    if (index < notifications.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(start = 50.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KycRow(kycStatus: KycAccessStatus?, onClick: () -> Unit) {
    val statusLabel = kycStatus?.kycStatus?.name?.lowercase()?.replaceFirstChar { it.uppercase() }
    SettingRow(
        title = "Identity verification (KYC)",
        subtitle = when {
            kycStatus == null -> "Checking status…"
            !kycStatus.kycRequired -> "Not required yet · $statusLabel"
            else -> statusLabel.orEmpty()
        },
        icon = { RowIcon(Icons.Default.VerifiedUser) },
        trailing = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.clickable(onClickLabel = "Manage verification", onClick = onClick),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RidingAndMapRows(state: SettingsUiState, onIntent: (SettingsIntent) -> Unit) {
    val settings: RideSettings = state.rideSettings
    SettingRow(
        title = "Your map marker",
        subtitle = "How other riders see you on the live map",
        icon = {
            RiderAvatar(
                name = state.myName.ifBlank { "Me" },
                markerIcon = state.markerIcon,
                markerColorHex = state.markerColorHex,
                size = 28.dp,
            )
        },
    )
    state.message?.let {
        StatusBanner(
            message = it,
            isError = true,
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 2.dp)
                .clickable(onClickLabel = "Dismiss") { onIntent(SettingsIntent.DismissMessage) },
        )
    }
    SettingRow(title = "Marker icon", icon = { RowIcon(Icons.Default.TwoWheeler) }) {
        ChipFlow {
            MarkerIcon.entries.forEach { icon ->
                SettingsChip(
                    label = listOf(icon.glyph, icon.label).filter { it.isNotBlank() }.joinToString(" "),
                    selected = state.markerIcon == icon,
                    onClick = { onIntent(SettingsIntent.SelectMarkerIcon(icon)) },
                )
            }
        }
    }
    SettingRow(title = "Marker colour", icon = { RowIcon(Icons.Default.Palette) }) {
        FlowRow(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MarkerIcon.COLOR_PALETTE_HEX.forEach { hex ->
                ColorSwatch(
                    hex = hex,
                    selected = state.markerColorHex.equals(hex, ignoreCase = true),
                    onClick = { onIntent(SettingsIntent.SelectMarkerColor(hex)) },
                )
            }
        }
    }
    GroupDivider()
    SettingRow(
        title = "Voice guidance",
        subtitle = "Spoken turn-by-turn directions",
        icon = { RowIcon(Icons.Default.RecordVoiceOver) },
        // Row-level toggleable handles input; the switch is purely visual to avoid double events.
        trailing = { Switch(checked = settings.voiceGuidanceEnabled, onCheckedChange = null) },
        modifier = Modifier.toggleable(
            value = settings.voiceGuidanceEnabled,
            role = Role.Switch,
            onValueChange = { onIntent(SettingsIntent.SetVoiceGuidance(it)) },
        ),
    )
    ChoiceRow("Units", Icons.Default.Speed, SpeedUnit.entries, settings.speedUnit, { it.label }) {
        onIntent(SettingsIntent.SetSpeedUnit(it))
    }
    ChoiceRow("Appearance", Icons.Default.DarkMode, AppearanceMode.entries, settings.appearance, { it.label }) {
        onIntent(SettingsIntent.SetAppearance(it))
    }
    ChoiceRow("Map type", Icons.Default.Layers, MapLayer.entries, settings.mapLayer, { it.label }) {
        onIntent(SettingsIntent.SetMapLayer(it))
    }
    GroupDivider()
    SettingRow(
        title = "During rides your live location, speed, battery and network are shared with your group",
        icon = { Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        titleMuted = true,
    )
}

/** Title and chips on one line when they fit (e.g. Units: km/h · mph). */
@Composable
private fun <T> ChoiceRow(
    title: String,
    icon: ImageVector,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    SettingRow(title = title, icon = { RowIcon(icon) }) {
        ChipFlow {
            options.forEach { option ->
                SettingsChip(label = label(option), selected = option == selected, onClick = { onSelect(option) })
            }
        }
    }
}

/**
 * Compact settings row (~48 dp) replacing Material's ListItem, whose fixed 56–88 dp rows made
 * the page long. Optional [content] (chips, swatches) sits under the title.
 */
@Composable
private fun SettingRow(
    title: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleMuted: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = if (content == null) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) { icon() }
        Column(modifier = Modifier.weight(1f).padding(top = if (content == null) 0.dp else 4.dp)) {
            Text(
                title,
                style = if (titleMuted) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
                color = if (titleMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content?.invoke()
        }
        trailing?.invoke()
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 2.dp)) { content() }
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = 14.dp),
    )
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun SettingsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        shape = PillShape,
        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun ColorSwatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = "Marker colour $hex"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(parseHexColor(hex))
                .border(
                    width = if (selected) 3.dp else 0.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun transparentListItemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

private fun groupItemShape(index: Int, count: Int): Shape {
    val radius = 20.dp
    return when {
        count == 1 -> RoundedCornerShape(radius)
        index == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
        index == count - 1 -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        else -> RectangleShape
    }
}

val settingsModule = module {
    viewModel { SettingsViewModel(get(), get(), get()) }
}
