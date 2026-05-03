package ir.namoo.religiousprayers.ui.azkar

import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CopyAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Language
import com.byagowi.persiancalendar.ui.common.AppDropdownMenu
import com.byagowi.persiancalendar.ui.common.AppDropdownMenuCheckableItem
import com.byagowi.persiancalendar.ui.common.AppDropdownMenuItem
import com.byagowi.persiancalendar.ui.common.AppIconButton
import com.byagowi.persiancalendar.ui.theme.AppTheme
import com.byagowi.persiancalendar.ui.theme.appTopAppBarColors
import com.byagowi.persiancalendar.ui.utils.isLight
import com.byagowi.persiancalendar.ui.utils.materialCornerExtraLargeTop
import com.byagowi.persiancalendar.utils.applyAppLanguage
import ir.namoo.commons.utils.isNetworkConnected
import ir.namoo.commons.utils.toastMessage
import ir.namoo.quran.utils.KeepScreenOn
import ir.namoo.religiousprayers.ui.azkar.data.AzkarChapter
import ir.namoo.religiousprayers.ui.shared.LoadingUIElement
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.io.File

const val EXTRA_AZKAR_CHAPTER_ID = "chapterID"

class AzkarActivity : ComponentActivity() {

    private val viewModel: AzkarActivityViewModel by viewModel()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        applyEdgeToEdge(isBackgroundColorLight = false, isSurfaceColorLight = true)

        applyAppLanguage(this)
        super.onCreate(savedInstanceState)

        val chapterID = intent.getIntExtra(EXTRA_AZKAR_CHAPTER_ID, -1)
        if (chapterID == -1) {
            finish()
            return
        }
        val arabicFont = Typeface.createFromAsset(assets, "fonts/Quran_Bahij_Bold.ttf")
        val dir = getExternalFilesDir("azkar") ?: File(filesDir, "azkar")
        if (!dir.exists()) dir.mkdirs()
        viewModel.loadItems(chapterID, dir.absolutePath)
        setContent {
            AppTheme {
                val isBackgroundColorLight = MaterialTheme.colorScheme.background.isLight
                val isSurfaceColorLight = MaterialTheme.colorScheme.surface.isLight
                LaunchedEffect(isBackgroundColorLight, isSurfaceColorLight) {
                    applyEdgeToEdge(isBackgroundColorLight, isSurfaceColorLight)
                }
                val state = rememberLazyListState()
                val azkarItems = viewModel.azkarItems
                val azkarReferences = viewModel.azkarReferences
                val itemsState = viewModel.itemsState
                val clipboard = LocalClipboard.current
                LaunchedEffect(key1 = viewModel.playAll, key2 = viewModel.currentPlayingItem) {
                    runCatching {
                        val index = azkarItems.indexOfFirst { it.id == viewModel.currentPlayingItem }
                        if (viewModel.isPlaying && index != -1)
                            state.animateScrollToItem(index)

                    }
                }
                Scaffold(
                    topBar = {
                        AzkarToolbar(
                            chapter = viewModel.chapter,
                            azkarLang = viewModel.azkarLang,
                            playAll = viewModel.playAll,
                            finish = ::finish,
                            share = {
                                val intent = Intent(Intent.ACTION_SEND)
                                intent.type = "text/plain"
                                intent.putExtra(Intent.EXTRA_TEXT, viewModel.description)
                                startActivity(
                                    Intent.createChooser(
                                        intent, resources.getString(R.string.share),
                                    ),
                                )

                            },
                            copy = {
                                lifecycleScope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(
                                            ClipData.newPlainText(
                                                getString(R.string.azkar), viewModel.description,
                                            ),
                                        ),
                                    )
                                    toastMessage(getString(R.string.copied))
                                }
                            },
                            updatePlayAll = { viewModel.updatePlayAll(it) },
                        )
                    },
                ) { paddingValues ->
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = paddingValues.calculateTopPadding()),
                        shape = materialCornerExtraLargeTop(),
                    ) {
                        KeepScreenOn()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                                .padding(bottom = paddingValues.calculateBottomPadding()),
                        ) {
                            AnimatedVisibility(visible = viewModel.isLoading) {
                                LoadingUIElement()
                            }
                            val itemCount = minOf(
                                azkarItems.size,
                                azkarReferences.size,
                                itemsState.size,
                            )
                            if (itemCount > 0)
                                LazyColumn(state = state) {
                                    items(count = itemCount, key = { index -> azkarItems[index].id }) { index ->
                                        val item = azkarItems[index]
                                        AzkarItemUIElement(
                                            item = item,
                                            reference = azkarReferences[index],
                                            lang = viewModel.azkarLang,
                                            arabicTypeface = arabicFont,
                                            itemState = itemsState[index],
                                            isPlaying = viewModel.isPlaying,
                                            isPlayingCurrentItem = viewModel.currentPlayingItem == item.id,
                                            duration = viewModel.totalDuration,
                                            currentPosition = viewModel.currentPosition,
                                            play = {
                                                viewModel.play(this@AzkarActivity, item)
                                            },
                                            pause = { viewModel.pause() },
                                            resume = { viewModel.resume() },
                                            seekTo = { viewModel.seekTo(it) },
                                            stop = { viewModel.stop() },
                                            download = {
                                                if (isNetworkConnected(this@AzkarActivity))
                                                    viewModel.downloadSound(item)
                                                else
                                                    Toast.makeText(
                                                        this@AzkarActivity,
                                                        getString(R.string.network_error_message),
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                            },
                                            delete = { viewModel.delete(item) },
                                            addReadCount = { viewModel.addReadCount(item) },
                                            resetReadCount = { viewModel.resetReadCount(item) },
                                        )
                                    }
                                }
                        }
                    }
                }
            }
        }
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onPause(owner: LifecycleOwner) {
                    super.onPause(owner)
                    viewModel.stop()
                }
            },
        )
    }//end of onCreate

    private fun applyEdgeToEdge(isBackgroundColorLight: Boolean, isSurfaceColorLight: Boolean) {
        val statusBarStyle =
            if (isBackgroundColorLight) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) enableEdgeToEdge(
            statusBarStyle,
            if (isSurfaceColorLight) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT),
        ) else enableEdgeToEdge(
            statusBarStyle,
            // Just don't tweak navigation bar in older Android versions, leave it to default
        )
    }

}//end of class

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AzkarToolbar(
    chapter: AzkarChapter?,
    playAll: Boolean,
    azkarLang: String,
    finish: () -> Unit,
    share: () -> Unit,
    copy: () -> Unit,
    updatePlayAll: (Boolean) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (!expanded) 0f
        else if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioMediumBouncy,
        ),
        label = "rotation",
    )
    TopAppBar(
        title = {
            Text(
                modifier = Modifier.basicMarquee(),
                text = when (azkarLang) {
                    Language.FA.code -> chapter?.persian
                    Language.CKB.code -> chapter?.kurdish
                    else -> chapter?.arabic
                } ?: "-",
            )
        },
        colors = appTopAppBarColors(),
        navigationIcon = {
            AppIconButton(
                icon = Icons.AutoMirrored.Default.ArrowBack,
                title = stringResource(
                    id = R.string.close,
                ),
            ) {
                finish()
            }
        },
        actions = {
            Box {
                AppIconButton(
                    icon = Icons.Default.MoreVert,
                    title = stringResource(id = R.string.more),
                    onClick = { expanded = !expanded },
                    modifier = Modifier.rotate(rotation),
                )
                AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    AppDropdownMenuItem(
                        text = { Text(text = stringResource(id = R.string.share)) },
                        onClick = {
                            share()
                            expanded = false
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = stringResource(id = R.string.share),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                    AppDropdownMenuItem(
                        text = { Text(text = stringResource(R.string.copy)) },
                        onClick = {
                            copy()
                            expanded = false
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Default.CopyAll,
                                contentDescription = stringResource(id = R.string.copy),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                    AppDropdownMenuCheckableItem(
                        text = { Text(stringResource(id = R.string.continue_play_azkar)) },
                        isChecked = playAll,
                        onValueChange = {
                            updatePlayAll(it)
                            expanded = false
                        },
                    )
                }
            }
        },
    )
}
