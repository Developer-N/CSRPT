package ir.namoo.quran.home

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AppShortcut
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailItemDefaults
import androidx.compose.material3.WideNavigationRailState
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.ui.common.ScrollShadow
import com.byagowi.persiancalendar.ui.theme.animateColor
import ir.namoo.quran.bookmarks.BookmarksScreen
import ir.namoo.quran.chapters.ChaptersScreen
import ir.namoo.quran.download.DownloadScreen
import ir.namoo.quran.mushaf.MushafScreen
import ir.namoo.quran.notes.NotesScreen
import ir.namoo.quran.search.SearchScreen
import ir.namoo.quran.settings.SettingsScreen
import ir.namoo.quran.sura.SuraScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Composable
fun QuranHomeScreen(
    reload: () -> Unit,
    finish: () -> Unit,
    createShortcut: () -> Unit,
    startSura: Int = -1,
    startAya: Int = -1,
    pageType: Int = 1,
    checkFiles: () -> Unit
) {
    val backStack = rememberNavBackStack(Screen.getScreen(startSura, startAya))
    val railState = rememberWideNavigationRailState()
    AppNavigationRail(railState, backStack, finish, createShortcut)
    SharedTransitionLayout {
        val coroutineScope = rememberCoroutineScope()
        val openNavigationRail: () -> Unit = { coroutineScope.launch { railState.expand() } }
        fun NavKey.navigate() = backStack.add(this)
        fun NavKey.navigateUp() {
            // If we aren't in the screen that this wasn't supposed to be called, just ignore, happens while transition
            if (this != backStack.lastOrNull()) return
            if (backStack.size > 1) backStack.removeLastOrNull() else finish()
        }
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            predictivePopTransitionSpec = {
                ContentTransform(fadeIn(), fadeOut())
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<Screen.Chapter> {
                    ChaptersScreen(
                        openNavigationRail = openNavigationRail,
                        navigateToSura = { sura -> sura.navigate() },
                        checkDBFile = checkFiles
                    )
                }
                entry<Screen.Sura> {
                    if (pageType == 0)
                        SuraScreen(
                            startSura = it.sura,
                            aya = it.aya,
                            openNavigationRail = openNavigationRail
                        )
                    else
                        MushafScreen(
                            sura = it.sura,
                            aya = it.aya,
                            openNavigationRail = openNavigationRail
                        )
                }
                entry<Screen.Search> {
                    SearchScreen(
                        navigationUp = { it.navigateUp() },
                        navigateToVerse = { sura, aya -> Screen.Sura(sura, aya).navigate() }
                    )
                }
                entry<Screen.Notes> {
                    NotesScreen(
                        openNavigationRail = openNavigationRail,
                        navigateToVerse = { sura, aya -> Screen.Sura(sura, aya).navigate() }
                    )
                }
                entry<Screen.Bookmarks> {
                    BookmarksScreen(
                        openNavigationRail = openNavigationRail,
                        navigateToVerse = { sura, aya -> Screen.Sura(sura, aya).navigate() }
                    )
                }
                entry<Screen.Download> {
                    DownloadScreen(openNavigationRail = openNavigationRail)
                }
                entry<Screen.Settings> {
                    SettingsScreen(
                        reload = reload,
                        openNavigationRail = openNavigationRail
                    )
                }
            }
        )
    }

//    LaunchedEffect(key1 = "startFromNotification") {
//        if (startSura != -1 && startAya != -1) navController.navigate("sura/$startSura/$startAya") {
//            popUpTo(chapterRoute)
//        }
//    }
}

sealed interface Screen : NavKey {
    @Serializable
    data object Chapter : Screen

    @Serializable
    data class Sura(val sura: Int, val aya: Int) : Screen

    @Serializable
    data object Search : Screen

    @Serializable
    data object Notes : Screen

    @Serializable
    data object Bookmarks : Screen

    @Serializable
    data object Download : Screen

    @Serializable
    data object Settings : Screen

    @Serializable
    data object Shortcut : Screen

    @Serializable
    data object Exit : Screen

    companion object {
        val navEntries = listOf(
            Triple(Chapter, Icons.Default.Menu, R.string.chapter),
            Triple(Search, Icons.Default.Search, R.string.search),
            Triple(Notes, Icons.Default.EditNote, R.string.notes),
            Triple(Bookmarks, Icons.Default.Bookmarks, R.string.bookmarks),
            Triple(Download, Icons.Default.CloudDownload, R.string.download),
            Triple(Settings, Icons.Default.Settings, R.string.settings),
            Triple(Shortcut, Icons.Default.AppShortcut, R.string.create_shortcut),
            Triple(Exit, Icons.Default.Cancel, R.string.exit),
        )

        fun getScreen(sura: Int, aya: Int): Screen {
            return if (sura > 0 && aya > 0)
                Sura(sura, aya)
            else
                Chapter
        }
    }
}

private val railWidth = 220.dp

@Composable
private fun AppNavigationRail(
    railState: WideNavigationRailState,
    backStack: NavBackStack<NavKey>,
    finish: () -> Unit,
    createShortcut: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val dir = LocalLayoutDirection.current
    val startPadding = WindowInsets.displayCutout.asPaddingValues().calculateStartPadding(dir)
    ModalWideNavigationRail(
        hideOnCollapse = true,
        colors = run {
            val colors = WideNavigationRailDefaults.colors()
            colors.copy(
                containerColor = animateColor(colors.containerColor).value,
                contentColor = animateColor(colors.contentColor).value,
                modalContainerColor = animateColor(colors.modalContainerColor).value,
                modalScrimColor = animateColor(colors.modalScrimColor).value,
                modalContentColor = animateColor(colors.modalContentColor).value,
            )
        },
        state = railState,
        modifier = Modifier.width(railWidth + startPadding),
        windowInsets = WindowInsets(),
    ) {
        Box {
            val scrollState = rememberScrollState()
            Column(modifier = Modifier.verticalScroll(scrollState)) {
                //####################################################  Header
                Row(
                    modifier = Modifier.padding(8.dp, 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Image(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeDefaults.ExtraLarge),
                        painter = painterResource(id = R.drawable.quran_drawer),
                        contentDescription = stringResource(id = R.string.quran),
                        contentScale = ContentScale.FillWidth

                    )
                }
                //#################################################### Items
                val defaultColors = WideNavigationRailItemDefaults.colors()
                val colors = defaultColors.copy(
                    selectedIconColor = animateColor(defaultColors.selectedIconColor).value,
                    selectedTextColor = animateColor(defaultColors.selectedTextColor).value,
                    selectedIndicatorColor = animateColor(defaultColors.selectedIndicatorColor).value,
                    unselectedIconColor = animateColor(defaultColors.unselectedIconColor).value,
                    unselectedTextColor = animateColor(defaultColors.unselectedTextColor).value,
                    disabledIconColor = animateColor(defaultColors.disabledIconColor).value,
                    disabledTextColor = animateColor(defaultColors.disabledTextColor).value,
                )
                Screen.navEntries.forEach { (screen, icon, titleId) ->
                    WideNavigationRailItem(
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        colors = colors,
                        railExpanded = true,
                        label = {
                            Text(
                                text = stringResource(titleId),
                                modifier = Modifier.width(railWidth - 104.dp),
                                maxLines = 1,
                                fontSize = LocalTextStyle.current.fontSize,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 6.sp,
                                    maxFontSize = LocalTextStyle.current.fontSize,
                                ),
                            )
                        },
                        selected = screen == backStack.lastOrNull(),
                        onClick = {
                            when (screen) {
                                Screen.Exit -> finish()
                                Screen.Shortcut -> {
                                    createShortcut()
                                    coroutineScope.launch { railState.collapse() }
                                }

                                else -> coroutineScope.launch {
                                    railState.collapse()
                                    if (backStack.lastOrNull() != screen) {
                                        backStack.add(screen)
                                    }
                                }
                            }
                        },
                    )
                }
            }
            ScrollShadow(scrollState)
        }
    }
}

