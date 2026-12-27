package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.R
import com.kingzcheung.xime.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.settings.HomeBanner
import com.kingzcheung.xime.settings.HomeIndex
import com.kingzcheung.xime.settings.HomeSection
import com.kingzcheung.xime.viewmodel.LayoutMarketViewModel
import com.kingzcheung.xime.viewmodel.MarketHomeViewModel
import com.kingzcheung.xime.viewmodel.ModelManagementViewModel
import com.kingzcheung.xime.viewmodel.PluginMarketViewModel
import com.kingzcheung.xime.viewmodel.SchemaMarketViewModel
import kotlinx.coroutines.delay

/** 商店首页条目（跨方案/模型/插件/布局四个子索引的引用解析结果）。 */
private sealed interface HomeEntry {
    val id: String
    val title: String
    val subtitle: String
    val detailType: String
}

private data class HomeSchemeEntry(
    override val id: String,
    override val title: String,
    override val subtitle: String,
) : HomeEntry { override val detailType = "scheme" }

private data class HomeModelEntry(
    override val id: String,
    override val title: String,
    override val subtitle: String,
) : HomeEntry { override val detailType = "model" }

private data class HomePluginEntry(
    override val id: String,
    override val title: String,
    override val subtitle: String,
) : HomeEntry { override val detailType = "plugin" }

private data class HomeLayoutEntry(
    override val id: String,
    override val title: String,
    override val subtitle: String,
) : HomeEntry { override val detailType = "layout" }

/**
 * 扩展商店「精选」首页：按 home.yaml 动态渲染轮播、分类与内容区块。
 * 区块条目只引用各子索引的 type + id，点击跳转对应详情页；分类点击切到对应 Tab。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeMarketTab(
    onNavigateToDetail: (String) -> Unit,
    onNavigateToModelDetail: (String) -> Unit,
    onNavigateToPluginDetail: (String) -> Unit,
    onNavigateToLayoutDetail: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
) {
    val homeViewModel: MarketHomeViewModel = viewModel()
    val schemaViewModel: SchemaMarketViewModel = viewModel()
    val modelViewModel: ModelManagementViewModel = viewModel()
    val pluginViewModel: PluginMarketViewModel = viewModel()
    val layoutViewModel: LayoutMarketViewModel = viewModel()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val schemaState by schemaViewModel.uiState.collectAsStateWithLifecycle()
    val modelState by modelViewModel.uiState.collectAsStateWithLifecycle()
    val pluginState by pluginViewModel.uiState.collectAsStateWithLifecycle()
    val layoutState by layoutViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    fun openEntry(entry: HomeEntry) {
        when (entry.detailType) {
            "scheme" -> onNavigateToDetail(entry.id)
            "model" -> onNavigateToModelDetail(entry.id)
            "plugin" -> onNavigateToPluginDetail(entry.id)
            "layout" -> onNavigateToLayoutDetail(entry.id)
        }
    }

    fun openRef(type: String, id: String) {
        when (type.trim().lowercase()) {
            "scheme" -> onNavigateToDetail(id)
            "model" -> onNavigateToModelDetail(id)
            "plugin" -> onNavigateToPluginDetail(id)
            "layout" -> onNavigateToLayoutDetail(id)
        }
    }

    fun allEntries(type: String): List<HomeEntry> = when (type.trim().lowercase()) {
        "scheme" -> schemaState.schemes.map {
            HomeSchemeEntry(it.scheme.id, it.scheme.name.ifBlank { it.scheme.id }, it.scheme.description)
        }
        "model" -> modelState.models.map {
            HomeModelEntry(it.model.id, it.model.name.ifBlank { it.model.id }, it.model.description)
        }
        "plugin" -> pluginState.plugins.map {
            HomePluginEntry(it.plugin.id, it.plugin.name.ifBlank { it.plugin.id }, it.plugin.description)
        }
        "layout" -> layoutState.layouts.map {
            HomeLayoutEntry(it.layout.id, it.layout.name.ifBlank { it.layout.id }, it.layout.description)
        }
        else -> emptyList()
    }

    fun resolveSection(section: HomeSection): List<HomeEntry> {
        val query = section.query
        val type = section.type.ifBlank { query?.type.orEmpty() }
        if (section.items.isNotEmpty()) {
            val all = allEntries(type)
            return section.items.mapNotNull { id -> all.firstOrNull { it.id == id } }
        }
        var list = allEntries(query?.type?.ifBlank { type }.orEmpty())
        val tag = query?.tag.orEmpty()
        if (tag.isNotBlank()) {
            list = list.filter { entry ->
                when (entry) {
                    is HomeSchemeEntry -> schemaState.schemes.firstOrNull { it.scheme.id == entry.id }
                        ?.scheme?.tags?.contains(tag) == true
                    is HomeLayoutEntry -> layoutState.layouts.firstOrNull { it.layout.id == entry.id }
                        ?.layout?.tags?.contains(tag) == true
                    else -> false
                }
            }
        }
        val limit = query?.limit ?: 0
        if (limit > 0) list = list.take(limit)
        return list
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (homeState.isLoading && homeState.home.sections.isEmpty() && homeState.home.banners.isEmpty()) {
            item {
                MarketCenterBox(
                    modifier = Modifier.fillParentMaxSize(),
                    content = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(tr(R.string.s_zhengzaijiazaizhutiyubuju), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                )
            }
        } else if (homeState.errorMessage != null && homeState.home.sections.isEmpty() && homeState.home.banners.isEmpty()) {
            item {
                MarketCenterBox(
                    modifier = Modifier.fillParentMaxSize(),
                    content = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                homeState.errorMessage ?: tr(R.string.s_jiazaishibai),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { homeViewModel.loadHome(manual = true) }) { Text(tr(R.string.s_zhongshi)) }
                        }
                    }
                )
            }
        } else {
            val banners = homeState.home.banners
            if (banners.isNotEmpty()) {
                item {
                    HomeBannerCarousel(
                        banners = banners,
                        onBannerClick = { banner -> openRef(banner.item.type, banner.item.id) },
                    )
                }
            }
            if (homeState.home.categories.isNotEmpty()) {
                item {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        homeState.home.categories.forEach { category ->
                            val targetTab = when (category.type.trim().lowercase()) {
                                "scheme" -> 1
                                "model" -> 2
                                "plugin" -> 3
                                "layout" -> 4
                                else -> 0
                            }
                            FilterChip(
                                selected = false,
                                onClick = { onSelectTab(targetTab) },
                                label = { Text(category.label.ifBlank { category.id }) },
                            )
                        }
                    }
                }
            }
            val sections = homeState.home.sections
            if (sections.isEmpty() && banners.isEmpty()) {
                item {
                    MarketCenterBox(
                        modifier = Modifier.fillParentMaxHeight(0.5f),
                        content = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(tr(R.string.s_zanwuneirong), style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(8.dp))
                                IconButton(onClick = { homeViewModel.loadHome(manual = true) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = tr(R.string.s_shuaxin))
                                }
                            }
                        }
                    )
                }
            } else {
                sections.forEach { section ->
                    val entries = removePlaceholder(resolveSection(section), homeState.home)
                    if (entries.isNotEmpty()) {
                        item(key = "header_${section.id}") {
                            HomeSectionHeader(section.title, section.subtitle)
                        }
                        item(key = "section_${section.id}") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(entries, key = { "${it.detailType}:${it.id}" }) { entry ->
                                    HomeEntryCard(entry = entry, onClick = { openEntry(entry) })
                                }
                            }
                        }
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (homeState.source.isNotBlank()) tr(R.string.s_shuaxin) + " · " + homeState.source else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

/** 占位过滤：索引条目尚未加载完成时不展示空卡片。 */
private fun removePlaceholder(entries: List<HomeEntry>, home: HomeIndex): List<HomeEntry> = entries

@Composable
private fun HomeBannerCarousel(
    banners: List<HomeBanner>,
    onBannerClick: (HomeBanner) -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { banners.size })
    if (banners.size > 1) {
        LaunchedEffect(banners.size) {
            while (true) {
                delay(4000)
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % banners.size)
            }
        }
    }
    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
        HorizontalPager(state = pagerState) { page ->
            val banner = banners[page]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onBannerClick(banner) },
            ) {
                if (banner.image.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(banner.image).crossfade(true).build(),
                        contentDescription = banner.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.secondaryContainer,
                                    )
                                )
                            )
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (banner.badge.isNotBlank()) {
                        Text(
                            banner.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(50),
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    if (banner.title.isNotBlank()) {
                        Text(
                            banner.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (banner.subtitle.isNotBlank()) {
                        Text(
                            banner.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (banners.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(banners.size) { index ->
                    Box(
                        modifier = Modifier
                            .size(if (index == pagerState.currentPage) 6.dp else 5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (index == pagerState.currentPage) Color.White
                                else Color.White.copy(alpha = 0.45f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeEntryCard(
    entry: HomeEntry,
    onClick: () -> Unit,
) {
    val icon: ImageVector = when (entry.detailType) {
        "scheme" -> Icons.Outlined.Translate
        "model" -> Icons.Outlined.Memory
        "plugin" -> Icons.Outlined.Extension
        else -> Icons.Outlined.Keyboard
    }
    Card(
        modifier = Modifier
            .width(220.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
