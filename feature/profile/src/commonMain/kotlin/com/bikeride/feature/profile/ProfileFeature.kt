package com.bikeride.feature.profile

import com.bikeride.core.designsystem.DenseTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.CenteredResponsiveColumn
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.RiderAvatar
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.model.Gender
import com.bikeride.core.model.MarkerIcon
import com.bikeride.core.model.UserBike
import com.bikeride.core.network.BikeDto
import com.bikeride.core.network.BikeRideApi
import com.bikeride.core.network.UserProfileUpsertDto
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Immutable
data class ProfileUiState(
    val phoneNumber: String = "",
    val email: String = "",
    val fullName: String = "",
    val ageText: String = "",
    val gender: Gender? = null,
    val bikes: List<UserBike> = emptyList(),
    val newBikeMake: String = "",
    val newBikeModel: String = "",
    val newBikeCc: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface ProfileIntent {
    data object Load : ProfileIntent
    data class PhoneChanged(val value: String) : ProfileIntent
    data class EmailChanged(val value: String) : ProfileIntent
    data class NameChanged(val value: String) : ProfileIntent
    data class AgeChanged(val value: String) : ProfileIntent
    data class GenderSelected(val gender: Gender) : ProfileIntent
    data class BikeMakeChanged(val value: String) : ProfileIntent
    data class BikeModelChanged(val value: String) : ProfileIntent
    data class BikeCcChanged(val value: String) : ProfileIntent
    data object AddBike : ProfileIntent
    data class DeleteBike(val bikeId: String) : ProfileIntent
    data object SaveProfile : ProfileIntent
}

sealed interface ProfileEffect {
    data object ProfileSaved : ProfileEffect
}

class ProfileViewModel(
    private val api: BikeRideApi,
) : MviViewModel<ProfileUiState, ProfileIntent, ProfileEffect>(ProfileUiState()) {

    init {
        onIntent(ProfileIntent.Load)
    }

    override fun onIntent(intent: ProfileIntent) {
        when (intent) {
            ProfileIntent.Load -> loadProfile()
            is ProfileIntent.PhoneChanged -> updateState { it.copy(phoneNumber = intent.value, errorMessage = null) }
            is ProfileIntent.EmailChanged -> updateState { it.copy(email = intent.value, errorMessage = null) }
            is ProfileIntent.NameChanged -> updateState { it.copy(fullName = intent.value, errorMessage = null) }
            is ProfileIntent.AgeChanged -> updateState { it.copy(ageText = intent.value.filter(Char::isDigit), errorMessage = null) }
            is ProfileIntent.GenderSelected -> updateState { it.copy(gender = intent.gender, errorMessage = null) }
            is ProfileIntent.BikeMakeChanged -> updateState { it.copy(newBikeMake = intent.value, errorMessage = null) }
            is ProfileIntent.BikeModelChanged -> updateState { it.copy(newBikeModel = intent.value, errorMessage = null) }
            is ProfileIntent.BikeCcChanged -> updateState { it.copy(newBikeCc = intent.value.filter(Char::isDigit), errorMessage = null) }
            ProfileIntent.AddBike -> addBike()
            is ProfileIntent.DeleteBike -> deleteBike(intent.bikeId)
            ProfileIntent.SaveProfile -> saveProfile()
        }
    }

    private fun loadProfile() {
        viewModelScope.launch {
            updateState { it.copy(isLoading = true) }
            when (val res = api.getMyProfile()) {
                is AppResult.Success -> {
                    val p = res.data
                    updateState {
                        it.copy(
                            phoneNumber = p.phoneNumber.orEmpty(),
                            email = p.email.orEmpty(),
                            fullName = p.fullName.orEmpty(),
                            ageText = p.age?.toString().orEmpty(),
                            gender = p.gender,
                            bikes = p.bikes,
                            isLoading = false,
                        )
                    }
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun addBike() {
        val state = currentState
        if (state.newBikeMake.isBlank() || state.newBikeModel.isBlank()) {
            updateState { it.copy(errorMessage = "Enter both bike make and model.") }
            return
        }
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            val dto = BikeDto(
                make = state.newBikeMake.trim(),
                model = state.newBikeModel.trim(),
                engineCc = state.newBikeCc.toIntOrNull(),
                isPrimary = state.bikes.isEmpty(),
            )
            when (val res = api.addBike(dto)) {
                is AppResult.Success -> updateState {
                    it.copy(
                        bikes = it.bikes + res.data,
                        newBikeMake = "",
                        newBikeModel = "",
                        newBikeCc = "",
                        isLoading = false,
                    )
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }

    private fun deleteBike(bikeId: String) {
        viewModelScope.launch {
            when (val res = api.deleteBike(bikeId)) {
                is AppResult.Success -> updateState { it.copy(bikes = it.bikes.filterNot { b -> b.id == bikeId }) }
                is AppResult.Error -> updateState { it.copy(errorMessage = res.error.message) }
            }
        }
    }

    private fun saveProfile() {
        val state = currentState
        val age = state.ageText.toIntOrNull()
        val validationError = when {
            state.phoneNumber.trim().length < 7 -> "Phone number is mandatory."
            state.fullName.trim().length < 2 -> "Enter your full name."
            age == null || age < 18 -> "Rider age must be 18 or older."
            state.gender == null -> "Please select your gender."
            state.bikes.isEmpty() -> "Add at least one bike to your garage."
            else -> null
        }
        if (validationError != null) {
            updateState { it.copy(errorMessage = validationError) }
            return
        }

        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            val req = UserProfileUpsertDto(
                phoneNumber = state.phoneNumber.trim(),
                email = state.email.trim().ifBlank { null },
                fullName = state.fullName.trim(),
                age = requireNotNull(age),
                gender = requireNotNull(state.gender),
            )
            when (val res = api.upsertProfile(req)) {
                is AppResult.Success -> {
                    updateState { it.copy(isLoading = false, bikes = res.data.bikes) }
                    sendEffect(ProfileEffect.ProfileSaved)
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
            }
        }
    }
}

@Composable
fun ProfileRoute(
    showBackButton: Boolean = true,
    onboardingMode: Boolean = false,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: ProfileViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is ProfileEffect.ProfileSaved) onSaved()
        }
    }
    ProfileScreen(
        state = state,
        showBackButton = showBackButton,
        onboardingMode = onboardingMode,
        onBack = onBack,
        onIntent = viewModel::onIntent,
    )
}

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    showBackButton: Boolean = true,
    onboardingMode: Boolean = false,
    onBack: () -> Unit,
    onIntent: (ProfileIntent) -> Unit,
) {
    // A failed save sets errorMessage; mirror the ViewModel rules so offending fields light up inline.
    val showErrors = state.errorMessage != null
    val errors = ProfileFieldErrors(
        fullName = "Enter your full name".takeIf { showErrors && state.fullName.trim().length < 2 },
        phone = "Phone number is required".takeIf { showErrors && state.phoneNumber.trim().length < 7 },
        age = state.ageText.toIntOrNull().let { age ->
            when {
                age != null && age < 18 -> "You must be 18 or older"
                showErrors && age == null -> "Enter your age"
                else -> null
            }
        },
        gender = "Select your gender".takeIf { showErrors && state.gender == null },
        garage = "Add at least one bike".takeIf { showErrors && state.bikes.isEmpty() },
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = if (onboardingMode) "Set up your profile" else "Profile",
                subtitle = if (onboardingMode) "Required before hosting or joining rides" else null,
                onBack = if (showBackButton) onBack else null,
            )
        },
        bottomBar = {
            ProfileBottomBar {
                state.errorMessage?.let { StatusBanner(message = it, isError = true) }
                PrimaryCtaButton(
                    text = if (onboardingMode) "Save & continue" else "Save",
                    onClick = { onIntent(ProfileIntent.SaveProfile) },
                    isLoading = state.isLoading,
                    icon = Icons.Default.Check,
                )
            }
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) { layout ->
            CenteredResponsiveColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                maxContentWidth = 640.dp,
                horizontalPadding = layout.horizontalPadding,
                verticalSpacing = 10.dp,
            ) {
                ProfileHeader(state)
                PersonalDetailsSection(state = state, errors = errors, onIntent = onIntent)
                GarageSection(state = state, garageError = errors.garage, onIntent = onIntent)
            }
        }
    }
}

@Immutable
private data class ProfileFieldErrors(
    val fullName: String?,
    val phone: String?,
    val age: String?,
    val gender: String?,
    val garage: String?,
)

@Composable
private fun ProfileHeader(state: ProfileUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RiderAvatar(
            name = state.fullName.ifBlank { "Rider" },
            markerIcon = MarkerIcon.INITIALS,
            markerColorHex = MarkerIcon.DEFAULT_COLOR_HEX,
            size = 48.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.fullName.ifBlank { "New rider" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val bikes = when (state.bikes.size) {
                0 -> "No bikes yet"
                1 -> "1 bike"
                else -> "${state.bikes.size} bikes"
            }
            Text(
                text = "${state.phoneNumber.ifBlank { state.email.ifBlank { "Add your phone number" } }} · $bikes",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonalDetailsSection(
    state: ProfileUiState,
    errors: ProfileFieldErrors,
    onIntent: (ProfileIntent) -> Unit,
) {
    SectionCard(
        title = "Personal details",
        subtitle = "* Required to host or join rides",
        icon = Icons.Default.Badge,
        contentPadding = 12.dp,
        spacing = 8.dp,
    ) {
        ProfileTextField(
            value = state.fullName,
            onValueChange = { onIntent(ProfileIntent.NameChanged(it)) },
            label = "Full name *",
            icon = Icons.Default.Person,
            error = errors.fullName,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTextField(
                value = state.phoneNumber,
                onValueChange = { onIntent(ProfileIntent.PhoneChanged(it)) },
                label = "Phone *",
                icon = Icons.Default.Phone,
                error = errors.phone,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1.6f),
            )
            ProfileTextField(
                value = state.ageText,
                onValueChange = { onIntent(ProfileIntent.AgeChanged(it)) },
                label = "Age 18+ *",
                icon = Icons.Default.Cake,
                error = errors.age,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
        }
        ProfileTextField(
            value = state.email,
            onValueChange = { onIntent(ProfileIntent.EmailChanged(it)) },
            label = "Email (optional)",
            icon = Icons.Default.Email,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Gender *",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Gender.entries.forEach { gender ->
                    val selected = state.gender == gender
                    FilterChip(
                        selected = selected,
                        onClick = { onIntent(ProfileIntent.GenderSelected(gender)) },
                        label = { Text(gender.displayName) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                        } else {
                            null
                        },
                        shape = PillShape,
                    )
                }
            }
            errors.gender?.let { InlineError(it) }
        }
    }
}

@Composable
private fun GarageSection(
    state: ProfileUiState,
    garageError: String?,
    onIntent: (ProfileIntent) -> Unit,
) {
    SectionCard(
        title = "Garage",
        subtitle = "* Add at least one motorcycle",
        icon = Icons.Rounded.TwoWheeler,
        contentPadding = 12.dp,
        spacing = 8.dp,
    ) {
        if (state.bikes.isEmpty()) {
            Text(
                text = "No bikes yet. Add your first one below.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column {
                state.bikes.forEachIndexed { index, bike ->
                    BikeRow(bike = bike, onRemove = { onIntent(ProfileIntent.DeleteBike(bike.id)) })
                    if (index < state.bikes.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
        garageError?.let { InlineError(it) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Add bike", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProfileTextField(
                value = state.newBikeMake,
                onValueChange = { onIntent(ProfileIntent.BikeMakeChanged(it)) },
                label = "Make",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.weight(1f),
            )
            ProfileTextField(
                value = state.newBikeModel,
                onValueChange = { onIntent(ProfileIntent.BikeModelChanged(it)) },
                label = "Model",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileTextField(
                value = state.newBikeCc,
                onValueChange = { onIntent(ProfileIntent.BikeCcChanged(it)) },
                label = "Engine cc",
                icon = Icons.Default.Speed,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onIntent(ProfileIntent.AddBike) }),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { onIntent(ProfileIntent.AddBike) },
                enabled = !state.isLoading,
                shape = PillShape,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Add", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun BikeRow(bike: UserBike, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.TwoWheeler,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${bike.make} ${bike.model}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            bike.engineCc?.let { cc ->
                Text(
                    text = "$cc cc",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Remove ${bike.make} ${bike.model}",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    icon: ImageVector? = null,
    error: String? = null,
    helper: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    DenseTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) } },
        isError = error != null,
        supportingText = error ?: helper,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier,
    )
}

@Composable
private fun InlineError(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

/** Pinned action area that rides above the navigation bar (bottom or side) and the keyboard. */
@Composable
private fun ProfileBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}

val profileModule = module {
    viewModel { ProfileViewModel(get()) }
}
