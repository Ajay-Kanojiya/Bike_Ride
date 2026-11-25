package com.bikeride.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.datastore.AppPreferencesRepository
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Immutable
data class OnboardingSlide(
    val title: String,
    val description: String,
    val stepHint: String,
    val vectorIcon: ImageVector,
)

@Immutable
data class OnboardingUiState(
    val slides: List<OnboardingSlide> = defaultSlides(),
)

sealed interface OnboardingIntent {
    data object CompleteOnboarding : OnboardingIntent
}

sealed interface OnboardingEffect {
    data object NavigateToAuth : OnboardingEffect
}

private fun defaultSlides(): List<OnboardingSlide> = listOf(
    OnboardingSlide(
        title = "Discover Rides Around You",
        description = "Instantly browse group bike rides happening within 30 km today or search any riding area.",
        stepHint = "Step 1 · Pick an area, date & route",
        vectorIcon = Icons.Rounded.TwoWheeler,
    ),
    OnboardingSlide(
        title = "Host & Set Mid-Route Stops",
        description = "Create a group ride with start, destination, boarding stops along the first 60% of your route, and group rules.",
        stepHint = "Step 2 · Host or join in one tap",
        vectorIcon = Icons.AutoMirrored.Rounded.AltRoute,
    ),
    OnboardingSlide(
        title = "Ride Verified, Ride Together",
        description = "See rider counts, gender breakdown, and estimated journey times (+20% group pace buffer) before rolling out.",
        stepHint = "Step 3 · Complete your rider profile & bikes",
        vectorIcon = Icons.Rounded.VerifiedUser,
    ),
)

class OnboardingViewModel(
    private val preferences: AppPreferencesRepository,
) : MviViewModel<OnboardingUiState, OnboardingIntent, OnboardingEffect>(OnboardingUiState()) {

    override fun onIntent(intent: OnboardingIntent) {
        when (intent) {
            OnboardingIntent.CompleteOnboarding -> {
                viewModelScope.launch {
                    preferences.markOnboardingCompleted()
                    sendEffect(OnboardingEffect.NavigateToAuth)
                }
            }
        }
    }
}

@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                OnboardingEffect.NavigateToAuth -> onFinished()
            }
        }
    }
    OnboardingScreen(
        slides = viewModel.uiState.value.slides,
        onComplete = { viewModel.onIntent(OnboardingIntent.CompleteOnboarding) },
    )
}

@Composable
fun OnboardingScreen(
    slides: List<OnboardingSlide>,
    onComplete: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onComplete) {
                    Text("Skip")
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(slides.size) { index ->
                        val active = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .size(width = if (active) 24.dp else 8.dp, height = 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                val isLast = pagerState.currentPage == slides.lastIndex
                Button(
                    onClick = {
                        if (isLast) onComplete()
                        else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(if (isLast) "Get Started" else "Next")
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { page ->
            val slide = slides[page]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Centered vector graphic emblem
                Surface(
                    modifier = Modifier.size(168.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = slide.vectorIcon,
                            contentDescription = slide.title,
                            modifier = Modifier.size(84.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(32.dp))
                Text(
                    text = slide.stepHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = slide.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = slide.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

val onboardingModule = module {
    viewModel { OnboardingViewModel(get()) }
}
