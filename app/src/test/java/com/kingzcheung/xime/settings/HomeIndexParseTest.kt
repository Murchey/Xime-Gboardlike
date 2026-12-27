package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeIndexParseTest {

    @Test
    fun `解析 home 索引轮播分类与区块`() {
        val yaml = """
            index_version: 1
            updated_at: "2026-12-26"
            banners:
              - badge: "新品"
                title: "元旦主题"
                subtitle: "限时体验"
                image: "https://example.com/banner.png"
                item: { type: layout, id: newyear }
            categories:
              - id: schemes
                label: 方案
                type: scheme
              - id: layouts
                label: 布局
                type: layout
                tag: 深色
            sections:
              - id: featured
                title: 精选推荐
                subtitle: 编辑推荐
                type: layout
                items: [newyear, pixel]
              - id: hot_plugins
                title: 热门插件
                query: { type: plugin, tag: 输入, limit: 4, sort: hot }
        """.trimIndent()
        val home = XimeIndexParser.parseHomeIndex(yaml)
        assertEquals("2026-12-26", home.updatedAt)
        assertEquals(1, home.banners.size)
        assertEquals("layout", home.banners[0].item.type)
        assertEquals("newyear", home.banners[0].item.id)
        assertEquals(2, home.categories.size)
        assertEquals("深色", home.categories[1].tag)
        assertEquals(2, home.sections.size)
        assertEquals(listOf("newyear", "pixel"), home.sections[0].items)
        assertEquals("plugin", home.sections[1].query?.type)
        assertEquals(4, home.sections[1].query?.limit)
        assertEquals("hot", home.sections[1].query?.sort)
        assertTrue(home.categories.isNotEmpty())
    }

    @Test
    fun `空 home 索引可用默认值`() {
        val home = XimeIndexParser.parseHomeIndex("index_version: 1")
        assertTrue(home.banners.isEmpty())
        assertTrue(home.categories.isEmpty())
        assertTrue(home.sections.isEmpty())
    }
}
