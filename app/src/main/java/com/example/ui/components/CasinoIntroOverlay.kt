package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CasinoSlate
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DeepBronze
import com.example.ui.theme.MutedChampagne
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RadiantGold
import com.example.ui.theme.VelvetNight
import com.example.ui.theme.VelvetRuby
import com.example.ui.theme.WarmIvory
import com.example.web.IntroStage

@Composable
fun CasinoIntroOverlay(
  isVisible: Boolean,
  stage: IntroStage,
  loadProgress: Int,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = isVisible,
    enter = fadeIn(tween(150)),
    exit = fadeOut(tween(480)) + scaleOut(targetScale = 1.05f, animationSpec = tween(480)),
    modifier = modifier.testTag("casino_intro_overlay"),
  ) {
    var launched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { launched = true }

    val emblemScale by
      animateFloatAsState(
        targetValue = if (launched) 1f else 0.72f,
        animationSpec =
          spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "emblemScale",
      )
    val contentAlpha by
      animateFloatAsState(
        targetValue = if (launched) 1f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "contentAlpha",
      )

    val infiniteTransition = rememberInfiniteTransition(label = "casinoIntroLoop")
    val ringRotation by
      infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec =
          infiniteRepeatable(animation = tween(durationMillis = 9000, easing = LinearEasing)),
        label = "ringRotation",
      )
    val counterRotation by
      infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec =
          infiniteRepeatable(animation = tween(durationMillis = 14000, easing = LinearEasing)),
        label = "counterRotation",
      )
    val pulseGlow by
      infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
          ),
        label = "pulseGlow",
      )
    val suitWave by
      infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "suitWave",
      )

    val animatedProgress by
      animateFloatAsState(
        targetValue = (loadProgress.coerceIn(8, 100)) / 100f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "introProgress",
      )

    val stageLabel =
      when (stage) {
        IntroStage.ANIMATING -> stringResource(R.string.loading_subtitle)
        IntroStage.WAITING_FOR_SITE -> stringResource(R.string.loading_securing)
        IntroStage.CLEANING_BADGE -> stringResource(R.string.loading_cleaning)
        IntroStage.READY -> stringResource(R.string.arena_title)
      }

    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(ObsidianVoid)
          .drawBehind {
            drawRect(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      ChampagneGold.copy(alpha = 0.14f * pulseGlow),
                      VelvetRuby.copy(alpha = 0.06f),
                      VelvetNight.copy(alpha = 0.92f),
                      ObsidianVoid,
                    ),
                  center = Offset(size.width * 0.5f, size.height * 0.42f),
                  radius = size.maxDimension * 0.68f,
                )
            )
          }
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(horizontal = 24.dp, vertical = 24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().alpha(contentAlpha),
      ) {
        // Animated Roulette / Casino Crest Medallion
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.size(188.dp).scale(emblemScale),
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f

            // Outer glowing halo
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(ChampagneGold.copy(alpha = 0.24f * pulseGlow), Color.Transparent)
                ),
              radius = radius,
            )

            // Rotating dashed roulette rim
            rotate(ringRotation) {
              drawCircle(
                brush = Brush.sweepGradient(listOf(ChampagneGold, DeepBronze, RadiantGold, ChampagneGold)),
                radius = radius - 8.dp.toPx(),
                style =
                  Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f),
                  ),
              )
            }

            // Counter-rotating inner fine gold ring
            rotate(counterRotation) {
              drawCircle(
                color = ChampagneGold.copy(alpha = 0.45f),
                radius = radius - 20.dp.toPx(),
                style =
                  Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f), 0f),
                  ),
              )
            }
          }

          Image(
            painter = painterResource(id = R.drawable.mada_match_icon_1796302090260),
            contentDescription = stringResource(R.string.arena_title),
            contentScale = ContentScale.Crop,
            modifier =
              Modifier.size(124.dp)
                .clip(CircleShape)
                .border(
                  width = 2.dp,
                  brush = Brush.linearGradient(listOf(RadiantGold, DeepBronze, ChampagneGold)),
                  shape = CircleShape,
                ),
          )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
          text = "MADA MATCH",
          style = MaterialTheme.typography.displaySmall,
          color = WarmIvory,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
          text = "ARENA CASINO",
          style =
            MaterialTheme.typography.labelMedium.copy(
              letterSpacing = 5.sp,
              fontWeight = FontWeight.SemiBold,
            ),
          color = ChampagneGold,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Animated 4-Suit Casino Emblem Chips
        Row(
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val suits = listOf("♠" to ChampagneGold, "♥" to VelvetRuby, "♣" to ChampagneGold, "♦" to VelvetRuby)
          suits.forEachIndexed { index, (symbol, tint) ->
            val distance = kotlin.math.abs(suitWave - index.toFloat())
            val active = distance < 0.75f || distance > 3.25f
            val chipScale by
              animateFloatAsState(
                targetValue = if (active) 1.18f else 0.94f,
                animationSpec = tween(220),
                label = "suitScale_$index",
              )
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier.size(34.dp)
                  .scale(chipScale)
                  .clip(CircleShape)
                  .background(CasinoSlate.copy(alpha = if (active) 0.95f else 0.65f))
                  .border(
                    width = 1.dp,
                    color = if (active) tint else tint.copy(alpha = 0.25f),
                    shape = CircleShape,
                  ),
            ) {
              Text(
                text = symbol,
                color = if (active) tint else tint.copy(alpha = 0.55f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Smooth loading bar & status label
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth(0.78f),
        ) {
          LinearProgressIndicator(
            progress = { animatedProgress },
            modifier =
              Modifier.fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50)),
            color = ChampagneGold,
            trackColor = CasinoSlate,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = stageLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MutedChampagne,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }
}
