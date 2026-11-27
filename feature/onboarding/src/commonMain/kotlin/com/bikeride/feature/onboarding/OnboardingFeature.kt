package com.bikeride.feature.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onComplete) {
                    Text("Skip", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(slides.size) { index ->
                            val active = pagerState.currentPage == index
                            val width by animateDpAsState(targetValue = if (active) 28.dp else 8.dp)
                            Box(
                                modifier = Modifier
                                    .size(width = width, height = 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    val isLast = pagerState.currentPage == slides.lastIndex
                    PrimaryCtaButton(
                        text = if (isLast) "Get Started" else "Next",
                        onClick = {
                            if (isLast) onComplete()
                            else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        },
                    )
                }
            }
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val slide = slides[page]
                if (layout.isLandscape || layout.isCompactHeight) {
                    // Landscape / short-screen horizontal layout so content never overflows
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = layout.horizontalPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 760.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                        ) {
                            OnboardingEmblem(icon = slide.vectorIcon, contentDescription = slide.title, compact = true)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = slide.stepHint,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                                Text(text = slide.title, style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    text = slide.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 460.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            OnboardingEmblem(icon = slide.vectorIcon, contentDescription = slide.title, compact = false)
                            Spacer(Modifier.height(32.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = slide.stepHint,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = slide.description,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingEmblem(
    icon: ImageVector,
    contentDescription: String,
    compact: Boolean,
) {
    val outerSize = if (compact) 136.dp else 184.dp
    val innerSize = if (compact) 104.dp else 142.dp
    val iconSize = if (compact) 54.dp else 74.dp

    Surface(
        modifier = Modifier.size(outerSize),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.size(innerSize),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        modifier = Modifier.size(iconSize),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

val onboardingModule = module {
    viewModel { OnboardingViewModel(get()) }
}
