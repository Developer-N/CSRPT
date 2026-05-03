package ir.namoo.religiousprayers.ui.settings.athan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.global.numeral
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

@Composable
fun AthanDownloadComponent(
    type: Int, onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AthanDownloadDialogViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val hasActiveDownloads by viewModel.hasActiveDownloads.collectAsState()
    val dialogTitle = stringResource(
        id = if (type == 1) R.string.download_athan_dialog_title else R.string.download_alarm_dialog_title,
    )

    val dismissDialog: () -> Unit = {
        if (!hasActiveDownloads) {
            viewModel.stopPreview()
            onDismiss()
        }
    }

    LaunchedEffect(key1 = type) {
        viewModel.loadData(type, context)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.stopPreview() }
    }

    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val athanState = viewModel.athanState

    AlertDialog(
        modifier = modifier,
        onDismissRequest = {
            if (!hasActiveDownloads) dismissDialog()
        },
        confirmButton = {
            TextButton(onClick = dismissDialog, enabled = !hasActiveDownloads) {
                Text(
                    text = stringResource(
                        id = if (hasActiveDownloads) {
                            R.string.close_after_downloads_finish
                        } else {
                            R.string.close
                        },
                    ),
                )
            }
        },
        title = {
            Text(
                text = dialogTitle,
                fontWeight = FontWeight.SemiBold,
            )
        },
        icon = {
            Box(contentAlignment = Alignment.Center) {
                AnimatedVisibility(
                    visible = isLoading,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    CircularProgressIndicator(strokeCap = StrokeCap.Round, strokeWidth = 4.dp)
                }
                Icon(
                    modifier = Modifier.padding(10.dp),
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .background(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.large,
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        text = errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                when {
                    isLoading && athanState.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(strokeCap = StrokeCap.Round)
                        }
                    }

                    athanState.isEmpty() -> {
                        Text(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            text = stringResource(id = R.string.athan_download_empty_message),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    else -> LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                    ) {
                        itemsIndexed(
                            items = athanState,
                            key = { _, athan -> athan.id },
                        ) { index, athan ->
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .animateItem()
                                    .animateContentSize(),
                                shape = MaterialTheme.shapes.extraLarge,
                            ) {
                                val progress by animateFloatAsState(
                                    targetValue = athan.progress,
                                    label = "progress",
                                )
                                val statusText = when {
                                    athan.isDownloading -> stringResource(id = R.string.downloading)
                                    athan.isPreviewLoading -> stringResource(id = R.string.athan_preview_loading)
                                    athan.isPreviewPlaying -> stringResource(id = R.string.athan_preview_playing)
                                    athan.isDownloaded -> stringResource(id = R.string.athan_downloaded_ready)
                                    else -> stringResource(id = R.string.athan_ready_to_download)
                                }
                                val statusColor = when {
                                    athan.isDownloading -> MaterialTheme.colorScheme.primary
                                    athan.isPreviewLoading || athan.isPreviewPlaying -> MaterialTheme.colorScheme.tertiary
                                    athan.isDownloaded -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                modifier = Modifier.padding(horizontal = 4.dp),
                                                text = numeral.format("${index + 1}: ${athan.name}"),
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Surface(
                                                color = statusColor.copy(alpha = 0.12f),
                                                contentColor = statusColor,
                                                shape = MaterialTheme.shapes.extraLarge,
                                            ) {
                                                AnimatedContent(targetState = statusText) {
                                                    Text(
                                                        modifier = Modifier.padding(horizontal = 4.dp),
                                                        text = it,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                viewModel.togglePreview(context, athan)
                                            },
                                            enabled = !athan.isDownloading && !athan.isPreviewLoading && !athan.isLoading,
                                            colors = IconButtonDefaults.iconButtonColors(
                                                contentColor = if (athan.isPreviewPlaying) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                            ),
                                        ) {
                                            AnimatedVisibility(
                                                visible = athan.isPreviewLoading || athan.isLoading,
                                                enter = fadeIn(),
                                                exit = fadeOut(),
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(32.dp),
                                                    strokeCap = StrokeCap.Round,
                                                    strokeWidth = 2.dp,
                                                )
                                            }
                                            Icon(
                                                imageVector = if (athan.isPreviewPlaying) Icons.Default.StopCircle else Icons.Default.PlayCircle,
                                                contentDescription = null,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (athan.isDownloading) viewModel.cancelDownload(
                                                    context,
                                                    athan,
                                                )
                                                else viewModel.download(context, athan)
                                            },
                                            enabled = !athan.isDownloaded || athan.isDownloading,
                                            colors = IconButtonDefaults.iconButtonColors(
                                                contentColor = if (athan.isDownloading) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    athan.isDownloading -> Icons.Default.StopCircle
                                                    athan.isDownloaded -> Icons.Default.CheckCircle
                                                    else -> Icons.Default.CloudDownload
                                                },
                                                contentDescription = stringResource(
                                                    id = when {
                                                        athan.isDownloading -> R.string.cancel
                                                        athan.isDownloaded -> R.string.downloaded
                                                        else -> R.string.download
                                                    },
                                                ),
                                            )
                                        }

                                    }

                                    AnimatedVisibility(visible = athan.isDownloading) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(text = numeral.format((progress * 100).toInt()) + "%")
                                                Text(
                                                    text = formatTransferProgress(
                                                        downloadedBytes = athan.downloadedBytes,
                                                        totalSize = athan.totalSize,
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 6.dp, horizontal = 8.dp),
                                                strokeCap = StrokeCap.Round,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

private fun formatDownloadSize(totalSize: Long): String {
    if (totalSize <= 0L) return "--"
    val megaBytes = totalSize / 1024f / 1024f
    return if (megaBytes >= 1f) String.format(Locale.getDefault(), "%.1fMB", megaBytes)
    else String.format(Locale.getDefault(), "%.0fKB", totalSize / 1024f)
}

private fun formatTransferProgress(downloadedBytes: Long, totalSize: Long): String {
    if (totalSize <= 0L) return formatDownloadSize(downloadedBytes)
    return "${formatDownloadSize(totalSize)} - ${formatDownloadSize(downloadedBytes)}"
}

