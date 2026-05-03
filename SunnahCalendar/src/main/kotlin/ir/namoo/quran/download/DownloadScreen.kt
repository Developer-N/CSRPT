package ir.namoo.quran.download

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.global.numeral
import com.byagowi.persiancalendar.ui.common.NavigationOpenNavigationRailIcon
import com.byagowi.persiancalendar.ui.theme.appTopAppBarColors
import com.byagowi.persiancalendar.ui.utils.materialCornerExtraLargeTop
import ir.namoo.commons.utils.isNetworkConnected
import ir.namoo.commons.utils.toastMessage
import ir.namoo.quran.settings.QariSelector
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedTransitionScope.DownloadScreen(
    openNavigationRail: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadQuranAudioViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(key1 = Unit) {
        viewModel.loadData()
    }
    val qariList = viewModel.qariList
    val chapters = viewModel.chapters
    val selectedStates = viewModel.selectedStateList
    val batchProgress = viewModel.batchProgress
    val canDownloadAll =
        selectedStates.any { !it.isDownloaded && !it.isDownloading && !it.isQueued }

    val networkError = stringResource(R.string.network_error_message)
    val progress by animateFloatAsState(targetValue = batchProgress.overallProgress)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(id = R.string.download_audios))
                },
                navigationIcon = {
                    NavigationOpenNavigationRailIcon(openNavigationRail)
                },
                colors = appTopAppBarColors(),
            )
        },
    ) { paddingValues ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            shape = materialCornerExtraLargeTop(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .padding(bottom = paddingValues.calculateBottomPadding()),
            ) {
                AnimatedVisibility(visible = viewModel.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        strokeCap = StrokeCap.Round,
                    )
                }
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                modifier = Modifier.padding(4.dp),
                                text = stringResource(id = R.string.select_quran_audio_for_download),
                                fontSize = 16.sp,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            QariSelector(
                                title = qariList.find { it.folderName == viewModel.selectedQari }?.name
                                    ?: "-",
                                enable = !viewModel.isLoading,
                                list = qariList,
                                selected = viewModel.selectedQari,
                                onSelectChange = { viewModel.updateSelectedQari(it) },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                modifier = Modifier.weight(1f),
                                text = stringResource(id = R.string.download_overall_progress),
                                fontSize = 14.sp,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = numeral.format(batchProgress.totalSuras),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(text = "/")
                                AnimatedContent(targetState = batchProgress.readyCount) {
                                    Text(
                                        text = numeral.format(it),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            progress = { progress },
                            strokeCap = StrokeCap.Round,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceAround,
                        ) {
                            FilledTonalButton(
                                modifier = Modifier.padding(horizontal = 4.dp),
                                onClick = {
                                    if (isNetworkConnected(context)) viewModel.downloadAllFiles()
                                    else context.toastMessage(msg = networkError)
                                },
                                enabled = !viewModel.isLoading && canDownloadAll,
                            ) {
                                Text(text = stringResource(id = R.string.download_all))
                            }
                            FilledTonalButton(
                                modifier = Modifier.padding(horizontal = 4.dp),
                                onClick = { viewModel.cancelAllDownloads() },
                                enabled = !viewModel.isLoading && batchProgress.canCancelAll,
                            ) {
                                Text(text = stringResource(id = R.string.cancel_all_downloads))
                            }
                            if (batchProgress.failedCount > 0) {
                                Text(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    text = stringResource(id = R.string.download_failed_count) + ": " +
                                            numeral.format(batchProgress.failedCount),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                //################################################
                if (chapters.isNotEmpty() && selectedStates.isNotEmpty()) LazyColumn(state = rememberLazyListState()) {
                    items(items = chapters, key = { it.sura }) { chapter ->
                        var showDeleteDialog by remember { mutableStateOf(false) }
                        QuranDownloadItem(
                            modifier = Modifier,
                            title = "${chapter.sura}: ${chapter.nameArabic}",
                            state = selectedStates.find { it.sura == chapter.sura }
                                ?: QuranDownloadItemState(chapter.sura),
                            onDownload = {
                                if (isNetworkConnected(context))
                                    viewModel.downloadFiles(chapter.sura)
                                else context.toastMessage(msg = networkError)
                            },
                            onDelete = { showDeleteDialog = true },
                            onCancel = { viewModel.cancelDownload(chapter.sura) },
                        )
                        if (showDeleteDialog) {
                            AlertDialog(
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "",
                                    )
                                },
                                title = { Text(text = stringResource(id = R.string.warning)) },
                                text = { Text(text = stringResource(id = R.string.delete_quran_audio_alert_message)) },
                                onDismissRequest = { showDeleteDialog = false },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            showDeleteDialog = false
                                            viewModel.deleteFiles(chapter.sura)
                                        },
                                    ) {
                                        Text(text = stringResource(id = R.string.yes))
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDeleteDialog = false }) {
                                        Text(text = stringResource(id = R.string.no))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
