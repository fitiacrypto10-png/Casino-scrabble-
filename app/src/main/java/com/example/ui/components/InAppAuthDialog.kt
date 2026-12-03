package com.example.ui.components

import android.view.ViewGroup
import android.webkit.WebView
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.CasinoSlate
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.GoldOutline
import com.example.ui.theme.MutedChampagne
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoyalEmerald
import com.example.ui.theme.VelvetNight
import com.example.ui.theme.VelvetRuby
import com.example.ui.theme.WarmIvory
import com.example.web.WebConfig

@Composable
fun InAppAuthDialog(
  popupWebView: WebView,
  popupTitle: String,
  popupUrl: String,
  popupProgress: Int,
  canGoBack: Boolean,
  isRetrying: Boolean,
  hasError: Boolean,
  errorMessage: String?,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onClose: () -> Unit,
) {
  Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Surface(
      color = ObsidianVoid,
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .imePadding()
          .testTag("in_app_auth_dialog"),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.fillMaxWidth()
              .background(VelvetNight)
              .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
          if (canGoBack) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.size(48.dp).testTag("auth_popup_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = WarmIvory,
              )
            }
          }

          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = RoyalEmerald,
            modifier = Modifier.padding(start = 8.dp).size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = popupTitle.ifBlank { stringResource(R.string.google_auth_title) },
              style = MaterialTheme.typography.titleMedium,
              color = WarmIvory,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text =
                if (popupUrl.isNotBlank()) WebConfig.displayHost(popupUrl)
                else stringResource(R.string.google_auth_subtitle),
              style = MaterialTheme.typography.labelSmall,
              color = MutedChampagne,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          IconButton(
            onClick = onClose,
            modifier = Modifier.size(48.dp).testTag("close_auth_popup_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.action_close),
              tint = WarmIvory,
            )
          }
        }

        if (popupProgress in 1..99 || isRetrying) {
          LinearProgressIndicator(
            progress = { if (isRetrying) 0.5f else popupProgress / 100f },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = ChampagneGold,
            trackColor = CasinoSlate,
          )
        } else {
          HorizontalDivider(color = GoldOutline, thickness = 0.5.dp)
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
          AndroidView(
            factory = {
              (popupWebView.parent as? ViewGroup)?.removeView(popupWebView)
              popupWebView
            },
            modifier = Modifier.fillMaxSize().alpha(if (hasError || isRetrying) 0f else 1f),
          )

          if (isRetrying) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.fillMaxSize().background(ObsidianVoid),
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = ChampagneGold)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                  text = stringResource(R.string.reconnecting_message),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MutedChampagne,
                )
              }
            }
          } else if (hasError) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.fillMaxSize().background(ObsidianVoid).padding(24.dp),
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier =
                  Modifier.widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(VelvetNight)
                    .border(1.dp, GoldOutline, RoundedCornerShape(20.dp))
                    .padding(24.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.WifiOff,
                  contentDescription = null,
                  tint = VelvetRuby,
                  modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                  text = stringResource(R.string.error_title),
                  style = MaterialTheme.typography.headlineMedium,
                  color = WarmIvory,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = errorMessage ?: stringResource(R.string.error_subtitle),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MutedChampagne,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                  onClick = onRetry,
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = ChampagneGold,
                      contentColor = ObsidianVoid,
                    ),
                  modifier = Modifier.height(48.dp).testTag("auth_popup_retry_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(text = stringResource(R.string.action_retry))
                }
              }
            }
          }
        }
      }
    }
  }
}
