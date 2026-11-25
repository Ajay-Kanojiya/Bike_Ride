package com.bikeride.feature.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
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
    showBackButton: Boolean,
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
        onBack = onBack,
        onIntent = viewModel::onIntent,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onIntent: (ProfileIntent) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rider Profile") },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = state.phoneNumber,
                onValueChange = { onIntent(ProfileIntent.PhoneChanged(it)) },
                label = { Text("Phone Number * (Mandatory)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.email,
                onValueChange = { onIntent(ProfileIntent.EmailChanged(it)) },
                label = { Text("Email (Optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.fullName,
                onValueChange = { onIntent(ProfileIntent.NameChanged(it)) },
                label = { Text("Full Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.ageText,
                onValueChange = { onIntent(ProfileIntent.AgeChanged(it)) },
                label = { Text("Age (18+) *") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Gender *", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Gender.entries.forEach { gender ->
                    FilterChip(
                        selected = state.gender == gender,
                        onClick = { onIntent(ProfileIntent.GenderSelected(gender)) },
                        label = { Text(gender.displayName) },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("Your Bike(s) *", style = MaterialTheme.typography.titleMedium)
            state.bikes.forEach { bike ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("${bike.make} ${bike.model}", style = MaterialTheme.typography.titleMedium)
                            bike.engineCc?.let { cc ->
                                Text("${cc}cc", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        IconButton(onClick = { onIntent(ProfileIntent.DeleteBike(bike.id)) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove bike")
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.newBikeMake,
                    onValueChange = { onIntent(ProfileIntent.BikeMakeChanged(it)) },
                    label = { Text("Make") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.newBikeModel,
                    onValueChange = { onIntent(ProfileIntent.BikeModelChanged(it)) },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.newBikeCc,
                    onValueChange = { onIntent(ProfileIntent.BikeCcChanged(it)) },
                    label = { Text("Engine CC") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { onIntent(ProfileIntent.AddBike) }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Add Bike")
                }
            }

            state.errorMessage?.let { err ->
                Text(text = err, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onIntent(ProfileIntent.SaveProfile) },
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("Save Profile & Continue")
            }
        }
    }
}

val profileModule = module {
    viewModel { ProfileViewModel(get()) }
}
