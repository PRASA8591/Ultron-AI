package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.core.OrbState
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.onGoogleSignInClicked
import com.example.ui.components.UltronOrbCanvas
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronErrorContainer
import com.example.ui.theme.UltronSurface
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val alphaAnim = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alphaAnim.animateTo(1f, animationSpec = tween(700))
        delay(1200)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_ultron_splash),
            contentDescription = "ULTRON splash background",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.55f),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .alpha(alphaAnim.value)
                .padding(24.dp),
        ) {
            UltronOrbCanvas(state = OrbState.THINKING, size = 180.dp)
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "ULTRON",
                style = MaterialTheme.typography.displayLarge.copy(letterSpacing = 8.sp),
                color = UltronTextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "පුද්ගලික AI සහායක • Sinhala First",
                style = MaterialTheme.typography.bodyLarge,
                color = UltronTextSecondary,
            )
        }
    }
}

private data class OnboardingSlide(
    val icon: ImageVector,
    val titleSi: String,
    val descriptionSi: String,
)

@Composable
fun AuthAndOnboardingScreen(
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
        )
    }

    val slides = remember {
        listOf(
            OnboardingSlide(
                icon = Icons.Filled.Mic,
                titleSi = "සිංහල, English හා මිශ්‍ර හඬ විධාන",
                descriptionSi = "'Hey ULTRON' කියා අවදි කර ඔබේ භාෂාවෙන්ම කතා කරන්න. Gemini AI බුද්ධියෙන් ස්වාභාවිකව තේරුම් ගනී.",
            ),
            OnboardingSlide(
                icon = Icons.Filled.RadioButtonChecked,
                titleSi = "Floating Red Orb අතුරුමුහුණත",
                descriptionSi = "වෙනත් Apps භාවිතා කරන අතරතුරත් තිරය මත ඇදගෙන යා හැකි ULTRON කවයෙන් ක්ෂණිකව සහාය ලබාගන්න.",
            ),
            OnboardingSlide(
                icon = Icons.Filled.PhoneAndroid,
                titleSi = "ආරක්ෂිත Android පාලනය",
                descriptionSi = "Apps විවෘත කිරීම, ෆ්ලෑෂ්ලයිට්, ශබ්දය, ඇමතුම් හා WhatsApp පණිවිඩ — සෑම සංවේදී ක්‍රියාවකටම ඔබගේ තහවුරු කිරීම අනිවාර්යයි.",
            ),
        )
    }
    val pagerState = rememberPagerState(pageCount = { slides.size })

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_ultron_splash),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.35f),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            UltronVoid.copy(alpha = 0.78f),
                            UltronVoid,
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(12.dp))
                UltronOrbCanvas(state = OrbState.IDLE, size = 132.dp)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "ULTRON",
                    style = MaterialTheme.typography.displayMedium.copy(letterSpacing = 6.sp),
                    color = UltronTextPrimary,
                )
                Text(
                    text = "UNIVERSAL ANDROID AI ASSISTANT",
                    style = MaterialTheme.typography.labelSmall,
                    color = UltronCrimson,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth(),
                ) { index ->
                    val slide = slides[index]
                    Surface(
                        color = UltronSurface.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(UltronCrimson.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = slide.icon,
                                    contentDescription = null,
                                    tint = UltronCrimson,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = slide.titleSi,
                                style = MaterialTheme.typography.titleLarge,
                                color = UltronTextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = slide.descriptionSi,
                                style = MaterialTheme.typography.bodyMedium,
                                color = UltronTextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(slides.size) { i ->
                        val selected = pagerState.currentPage == i
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (selected) 24.dp else 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) UltronCrimson else UltronTextMuted.copy(alpha = 0.5f))
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (authError != null) {
                    Surface(
                        color = UltronErrorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextPrimary,
                            modifier = Modifier.padding(12.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Button(
                    onClick = {
                        isLoading = true
                        authError = null
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                authError = msg
                            },
                            onAuthCancelled = {
                                isLoading = false
                            },
                        )
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UltronCrimson,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("google_sign_in_button"),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = "Google ගිණුමෙන් පිවිසෙන්න",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = UltronTextMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "ඔබේ මතකයන් සහ සැකසුම් ආරක්ෂිතව Cloud හි සුරැකේ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextMuted,
                    )
                }
            }
        }
    }
}
