package ir.namoo.religiousprayers.ui.azkar

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.entities.Language
import com.byagowi.persiancalendar.ui.common.AppDropdownMenuCheckableItem
import com.byagowi.persiancalendar.ui.common.AppDropdownMenuExpandableItem
import com.byagowi.persiancalendar.ui.common.AppDropdownMenuRadioItem
import com.byagowi.persiancalendar.ui.common.AppIconButton
import com.byagowi.persiancalendar.ui.common.NavigationOpenNavigationRailIcon
import com.byagowi.persiancalendar.ui.common.ThreeDotsDropdownMenu
import com.byagowi.persiancalendar.ui.theme.appTopAppBarColors
import com.byagowi.persiancalendar.ui.utils.materialCornerExtraLargeTop
import ir.namoo.commons.PREF_AZKAR_REINDER
import ir.namoo.commons.utils.appPrefsLite
import ir.namoo.religiousprayers.ui.shared.LoadingUIElement
import ir.namoo.religiousprayers.ui.shared.NothingFoundUIElement
import ir.namoo.religiousprayers.ui.shared.SearchAppBar
import org.koin.androidx.compose.koinViewModel

@Composable
fun SharedTransitionScope.AzkarScreen(
    openNavigationRail: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AzkarViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val chapters = viewModel.chapters

    LaunchedEffect(Unit) {
        viewModel.loadData()
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isReminderEnabled by rememberSaveable {
        mutableStateOf(context.appPrefsLite.getBoolean(PREF_AZKAR_REINDER, false))
    }
    val filteredChapters by remember(searchQuery, viewModel.isFavShowing, viewModel.azkarLang, chapters) {
        derivedStateOf {
            val normalizedQuery = searchQuery.trim()
            chapters.filter { chapter ->
                val matchesFavorite = !viewModel.isFavShowing || chapter.fav == 1
                val localizedTitle = when (viewModel.azkarLang) {
                    Language.FA.code -> chapter.persian
                    Language.CKB.code -> chapter.kurdish
                    else -> chapter.arabic
                }
                val matchesQuery = normalizedQuery.isBlank() ||
                    localizedTitle?.contains(normalizedQuery, ignoreCase = true) == true
                matchesFavorite && matchesQuery
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            BackHandler(enabled = viewModel.isSearchBoxIsOpen) { viewModel.closeSearch() }
            AnimatedVisibility(
                visible = viewModel.isSearchBoxIsOpen,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                SearchAppBar(
                    query = searchQuery,
                    updateQuery = { searchQuery = it },
                    closeSearchBar = {
                        searchQuery = ""
                        viewModel.closeSearch()
                    },
                )
            }
            AnimatedVisibility(
                !viewModel.isSearchBoxIsOpen, enter = expandVertically(), exit = shrinkVertically(),
            ) {
                DefaultAppBar(
                    openNavigationRail,
                    viewModel.isFavShowing,
                    openSearchBar = { viewModel.openSearch() },
                    isReminderEnabled = isReminderEnabled,
                    onReminderChange = {
                        isReminderEnabled = it
                        context.appPrefsLite.edit { putBoolean(PREF_AZKAR_REINDER, it) }
                    },
                    onShowBookmarkClick = viewModel::showBookmarks,
                    selectedLang = viewModel.azkarLang,
                    setLang = { viewModel.setLang(it) },
                )
            }
        },
    ) { paddingValues ->
        Surface(
            shape = materialCornerExtraLargeTop(),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .padding(bottom = paddingValues.calculateBottomPadding()),
            ) {
                AnimatedVisibility(viewModel.isLoading) {
                    LoadingUIElement()
                }
                val listState = rememberLazyListState()
                if (filteredChapters.isNotEmpty()) {
                    LazyColumn(state = listState) {
                        items(items = filteredChapters, key = { chapter -> chapter.id }) { zikr ->
                            Box(
                                modifier = Modifier.animateItem(
                                    fadeInSpec = null, fadeOutSpec = null,
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessLow,
                                    ),
                                ),
                            ) {
                                AzkarChapterUI(
                                    zikr,
                                    searchText = searchQuery,
                                    lang = viewModel.azkarLang,
                                    onFavClick = { zkr -> viewModel.updateAzkarChapter(zkr) },
                                    onCardClick = { id ->
                                        context.startActivity(
                                            Intent(
                                                context, AzkarActivity::class.java,
                                            ).apply {
                                                putExtra(EXTRA_AZKAR_CHAPTER_ID, id)
                                            },
                                        )
                                    },
                                )
                            }
                        }
                    }
                } else if (!viewModel.isLoading && searchQuery.isNotEmpty()) {
                    NothingFoundUIElement()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedTransitionScope.DefaultAppBar(
    openNavigationRail: () -> Unit,
    isFavoriteShown: Boolean,
    openSearchBar: () -> Unit,
    isReminderEnabled: Boolean,
    onReminderChange: (Boolean) -> Unit,
    onShowBookmarkClick: (Boolean) -> Unit,
    selectedLang: String,
    setLang: (String) -> Unit,
) {
    TopAppBar(
        title = {
            Column {
                Text(text = stringResource(id = R.string.azkar))
                Text(
                    text = stringResource(id = R.string.hisnulmuslim),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        colors = appTopAppBarColors(),
        navigationIcon = {
            NavigationOpenNavigationRailIcon(
                openNavigationRail,
            )
        },
        actions = {
            AppIconButton(
                icon = Icons.Default.Search, title = stringResource(id = R.string.search),
            ) {
                openSearchBar()
            }
            AnimatedContent(
                targetState = isFavoriteShown, label = "bookmark",
                transitionSpec = {
                    if (isFavoriteShown)
                        slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        ) { -it } togetherWith slideOutHorizontally { it }
                    else
                        slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        ) { it } togetherWith slideOutHorizontally { -it }
                },
            ) {
                AppIconButton(
                    icon = if (it) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    title = stringResource(id = R.string.favorite),
                ) { onShowBookmarkClick(!isFavoriteShown) }
            }

            ThreeDotsDropdownMenu { closeMenu ->
                AppDropdownMenuCheckableItem(
                    text = { Text(stringResource(id = R.string.azkar_reminder)) },
                    isChecked = isReminderEnabled,
                    onValueChange = {
                        onReminderChange(it)
                        closeMenu()
                    },
                )
                HorizontalDivider()
                var showLanguageSubMenu by rememberSaveable { mutableStateOf(false) }
                AppDropdownMenuExpandableItem(
                    text = { Text(stringResource(R.string.language)) },
                    isExpanded = showLanguageSubMenu,
                    onClick = { showLanguageSubMenu = !showLanguageSubMenu },
                )

                listOf(Language.FA, Language.CKB, Language.AR).forEach { lang ->
                    AnimatedVisibility(visible = showLanguageSubMenu) {
                        AppDropdownMenuRadioItem(
                            text = { Text(lang.nativeName) },
                            isSelected = lang.code == selectedLang,
                            setSelected = {
                                setLang(lang.code)
                                closeMenu()
                            },
                        )
                    }
                }
            }
        },
    )
}
