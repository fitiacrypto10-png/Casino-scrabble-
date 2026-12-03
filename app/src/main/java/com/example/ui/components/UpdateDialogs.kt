package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CasinoSlate
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.MutedChampagne
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoyalEmerald
import com.example.ui.theme.VelvetNight
import com.example.ui.theme.VelvetRuby
import com.example.ui.theme.WarmIvory
import com.example.update.GitHubRelease
import com.example.update.UpdatePhase

@Composable
fun UpdateFlowDialogs(
  phase: UpdatePhase,
  currentVersion: String,
  onStartDownload: (GitHubRelease) -> Unit,
  onCancelDownload: () -> Unit,
  onDismissPrompt: () -> Unit,
  onRequestUnknownSourcesPermission: () -> Unit,
) {
  when (phase) {
    is UpdatePhase.Available -> {
      AlertDialog(
        onDismissRequest = onDismissPrompt,
        containerColor = VelvetNight,
        titleContentColor = WarmIvory,
        textContentColor = MutedChampagne,
        icon = {
          Icon(
            imageVector = Icons.Rounded.CloudDownload,
            contentDescription = null,
            tint = ChampagneGold,
            modifier = Modifier.size(34.dp),
          )
        },
        title = {
          Text(
            text = stringResource(R.string.update_available_title),
            style = MaterialTheme.typography.headlineMedium,
          )
        },
        text = {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Text(
              text =
                stringResource(
                  R.string.update_available_version,
                  phase.release.versionName,
                  currentVersion,
                ),
              style = MaterialTheme.typography.titleMedium,
              color = RoyalEmerald,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text =
                phase.release.releaseNotes.ifBlank {
                  stringResource(R.string.update_available_default_notes)
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MutedChampagne,
            )
          }
        },
        confirmButton = {
          Button(
            onClick = { onStartDownload(phase.release) },
            colors =
              ButtonDefaults.buttonColors(
                containerColor = ChampagneGold,
                contentColor = ObsidianVoid,
              ),
            modifier = Modifier.height(48.dp).testTag("confirm_update_button"),
          ) {
            Text(text = stringResource(R.string.action_update_now))
          }
        },
        dismissButton = {
          TextButton(
            onClick = onDismissPrompt,
            modifier = Modifier.height(48.dp).testTag("dismiss_update_button"),
          ) {
            Text(text = stringResource(R.string.action_later), color = MutedChampagne)
          }
        },
      )
    }

    is UpdatePhase.Downloading -> {
      AlertDialog(
        onDismissRequest = {},
        containerColor = VelvetNight,
        titleContentColor = WarmIvory,
        textContentColor = MutedChampagne,
        icon = {
          Icon(
            imageVector = Icons.Rounded.CloudDownload,
            contentDescription = null,
            tint = ChampagneGold,
            modifier = Modifier.size(32.dp),
          )
        },
        title = {
          Text(
            text = stringResource(R.string.update_downloading_title),
            style = MaterialTheme.typography.headlineMedium,
          )
        },
        text = {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (phase.progress > 0) {
              LinearProgressIndicator(
                progress = { (phase.progress.coerceIn(0, 100)) / 100f },
                modifier =
                  Modifier.fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CasinoSlate),
                color = ChampagneGold,
                trackColor = CasinoSlate,
              )
            } else {
              LinearProgressIndicator(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(CasinoSlate),
                color = ChampagneGold,
                trackColor = CasinoSlate,
              )
            }
            Text(
              text =
                stringResource(
                  R.string.update_downloading_progress,
                  phase.release.versionName,
                  phase.progress,
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = WarmIvory,
            )
          }
        },
        confirmButton = {},
        dismissButton = {
          TextButton(
            onClick = onCancelDownload,
            modifier = Modifier.height(48.dp).testTag("cancel_download_button"),
          ) {
            Text(text = stringResource(R.string.action_cancel), color = MutedChampagne)
          }
        },
      )
    }

    is UpdatePhase.NeedsUnknownSourcePermission -> {
      AlertDialog(
        onDismissRequest = onDismissPrompt,
        containerColor = VelvetNight,
        titleContentColor = WarmIvory,
        textContentColor = MutedChampagne,
        icon = {
          Icon(
            imageVector = Icons.Rounded.Security,
            contentDescription = null,
            tint = ChampagneGold,
            modifier = Modifier.size(34.dp),
          )
        },
        title = {
          Text(
            text = stringResource(R.string.update_permission_title),
            style = MaterialTheme.typography.headlineMedium,
          )
        },
        text = {
          Text(
            text = stringResource(R.string.update_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MutedChampagne,
          )
        },
        confirmButton = {
          Button(
            onClick = onRequestUnknownSourcesPermission,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = ChampagneGold,
                contentColor = ObsidianVoid,
              ),
            modifier = Modifier.height(48.dp).testTag("authorize_install_button"),
          ) {
            Text(text = stringResource(R.string.action_authorize_install))
          }
        },
        dismissButton = {
          TextButton(
            onClick = onDismissPrompt,
            modifier = Modifier.height(48.dp).testTag("cancel_permission_button"),
          ) {
            Text(text = stringResource(R.string.action_later), color = MutedChampagne)
          }
        },
      )
    }

    is UpdatePhase.Error -> {
      AlertDialog(
        onDismissRequest = onDismissPrompt,
        containerColor = VelvetNight,
        titleContentColor = WarmIvory,
        textContentColor = MutedChampagne,
        icon = {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = VelvetRuby,
            modifier = Modifier.size(32.dp),
          )
        },
        title = {
          Text(
            text = stringResource(R.string.update_error_title),
            style = MaterialTheme.typography.headlineMedium,
          )
        },
        text = {
          Text(
            text = phase.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MutedChampagne,
          )
        },
        confirmButton = {
          Button(
            onClick = onDismissPrompt,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = ChampagneGold,
                contentColor = ObsidianVoid,
              ),
            modifier = Modifier.height(48.dp).testTag("close_update_error_button"),
          ) {
            Text(text = stringResource(R.string.action_close))
          }
        },
      )
    }

    UpdatePhase.Idle,
    UpdatePhase.Checking -> Unit
  }
}
