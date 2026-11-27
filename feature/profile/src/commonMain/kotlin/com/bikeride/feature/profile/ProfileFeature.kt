package com.bikeride.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.font.FontWeight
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
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.model.Gender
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    showBackButton: Boolean = true,
    onboardingMode: Boolean = false,
    onBack: () -> Unit,
    onIntent: (ProfileIntent) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Rider Profile",
                subtitle = if (onboardingMode) "Complete your profile to start riding" else "Manage your details & garage",
                onBack = if (showBackButton) onBack else null,
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            CenteredResponsiveColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
                maxContentWidth = 760.dp,
                horizontalPadding = layout.horizontalPadding,
                verticalSpacing = 16.dp,
            ) {
                // Rider Hero Identity Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            val initial = state.fullName.trim().firstOrNull()?.uppercaseChar()?.toString()
                            if (initial != null) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.fullName.ifBlank { "New Rider" },
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append(if (state.bikes.isEmpty()) "No bikes added yet" else "${state.bikes.size} bike${if (state.bikes.size == 1) "" else "s"} in garage")
                                    state.ageText.toIntOrNull()?.let { append(" · $it yrs") }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Personal Information Section
                SectionCard(
                    title = "Personal Details",
                    subtitle = "Fields marked * are required to host or join rides",
                    icon = Icons.Default.Badge,
                ) {
                    if (layout.isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = state.fullName,
                                onValueChange = { onIntent(ProfileIntent.NameChanged(it)) },
                                label = { Text("Full Name *") },
                                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(2f),
                            )
                            OutlinedTextField(
                                value = state.ageText,
                                onValueChange = { onIntent(ProfileIntent.AgeChanged(it)) },
                                label = { Text("Age (18+) *") },
                                leadingIcon = { Icon(Icons.Default.Cake, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = state.phoneNumber,
                                onValueChange = { onIntent(ProfileIntent.PhoneChanged(it)) },
                                label = { Text("Phone Number *") },
                                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.email,
                                onValueChange = { onIntent(ProfileIntent.EmailChanged(it)) },
                                label = { Text("Email (Optional)") },
                                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = state.fullName,
                            onValueChange = { onIntent(ProfileIntent.NameChanged(it)) },
                            label = { Text("Full Name *") },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.phoneNumber,
                            onValueChange = { onIntent(ProfileIntent.PhoneChanged(it)) },
                            label = { Text("Phone Number * (Mandatory)") },
                            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.email,
                            onValueChange = { onIntent(ProfileIntent.EmailChanged(it)) },
                            label = { Text("Email (Optional)") },
                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.ageText,
                            onValueChange = { onIntent(ProfileIntent.AgeChanged(it)) },
                            label = { Text("Age (18+) *") },
                            leadingIcon = { Icon(Icons.Default.Cake, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = ModernInputShape,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Text(
                        text = "Gender *",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Gender.entries.forEach { gender ->
                            val selected = state.gender == gender
                            FilterChip(
                                selected = selected,
                                onClick = { onIntent(ProfileIntent.GenderSelected(gender)) },
                                label = { Text(gender.displayName) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }

                // Garage / Bikes Section
                SectionCard(
                    title = "Your Garage *",
                    subtitle = "Add at least one motorcycle to ride with the pack",
                    icon = Icons.Rounded.TwoWheeler,
                ) {
                    if (state.bikes.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No bikes added yet. Enter your bike make & model below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.bikes.forEach { bike ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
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
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                bike.engineCc?.let { cc ->
                                                    Text(
                                                        text = "${cc} cc",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(onClick = { onIntent(ProfileIntent.DeleteBike(bike.id)) }) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Remove bike",
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Add Bike Inputs — responsive for compact vs wide viewports
                    if (layout.isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = state.newBikeMake,
                                onValueChange = { onIntent(ProfileIntent.BikeMakeChanged(it)) },
                                label = { Text("Make") },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.newBikeModel,
                                onValueChange = { onIntent(ProfileIntent.BikeModelChanged(it)) },
                                label = { Text("Model") },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.newBikeCc,
                                onValueChange = { onIntent(ProfileIntent.BikeCcChanged(it)) },
                                label = { Text("CC") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(0.7f),
                            )
                            FilledTonalButton(
                                onClick = { onIntent(ProfileIntent.AddBike) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(54.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.newBikeMake,
                                onValueChange = { onIntent(ProfileIntent.BikeMakeChanged(it)) },
                                label = { Text("Make") },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.newBikeModel,
                                onValueChange = { onIntent(ProfileIntent.BikeModelChanged(it)) },
                                label = { Text("Model") },
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = state.newBikeCc,
                                onValueChange = { onIntent(ProfileIntent.BikeCcChanged(it)) },
                                label = { Text("Engine CC") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = ModernInputShape,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = { onIntent(ProfileIntent.AddBike) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(54.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Bike")
                            }
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    StatusBanner(message = err, isError = true)
                }

                PrimaryCtaButton(
                    text = if (onboardingMode) "Save Profile & Continue" else "Save Changes",
                    onClick = { onIntent(ProfileIntent.SaveProfile) },
                    isLoading = state.isLoading,
                )

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

val profileModule = module {
    viewModel { ProfileViewModel(get()) }
}
