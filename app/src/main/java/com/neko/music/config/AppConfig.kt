package com.neko.music.config

import androidx.compose.ui.graphics.Color

/**
 * 应用配置类
 * 用于管理所有硬编码的配置值，便于统一管理和修改
 */
object AppConfig {
    
    // ==================== 触摸事件配置 ====================
    object TouchConfig {
        const val TOUCH_SLOP_DEFAULT = 8f // 触摸阈值（像素）
        const val CLICK_DURATION_MAX = 300L // 点击最大持续时间（毫秒）
        const val CLICK_DISTANCE_MAX = 10f // 点击最大移动距离（像素）
    }
    
    // ==================== 悬浮窗配置 ====================
    object FloatWindowConfig {
        const val DEFAULT_X = 0 // 默认水平位置
        const val DEFAULT_Y = 80 // 默认垂直位置
        const val UPDATE_INTERVAL = 500L // 更新间隔（毫秒）
    }
    
    // ==================== 桌面歌词配置 ====================
    object DesktopLyricConfig {
        const val DEFAULT_Y = 100 // 默认垂直位置
        const val UPDATE_INTERVAL = 500L // 更新间隔（毫秒）
    }
    
    // ==================== 排名配置 ====================
    object RankingConfig {
        val GOLD_COLOR = Color(0xFFFFD700) // 金色
        val SILVER_COLOR = Color(0xFFC0C0C0) // 银色
        val BRONZE_COLOR = Color(0xFFCD7F32) // 铜色
    }
    
    // ==================== 状态码配置 ====================
    object StatusCode {
        const val SUCCESS = 200
        const val NOT_FOUND = 404
        const val SERVER_ERROR = 500
        const val NETWORK_ERROR = 1001
        const val PARSE_ERROR = 1002
    }
    
    // ==================== API配置 ====================
    object ApiConfig {
        const val DEFAULT_TIMEOUT = 30000L // 默认超时时间（毫秒）
        const val RETRY_COUNT = 3 // 重试次数
        const val PAGE_SIZE_DEFAULT = 20 // 默认分页大小
    }
    
    // ==================== 缓存配置 ====================
    object CacheConfig {
        const val MAX_CACHE_SIZE = 100 * 1024 * 1024L // 最大缓存大小（100MB）
        const val CACHE_EXPIRE_TIME = 24 * 60 * 60 * 1000L // 缓存过期时间（24小时）
    }
    
    // ==================== 播放器配置 ====================
    object PlayerConfig {
        const val SEEK_INTERVAL = 1000L // 快进快退间隔（毫秒）
        const val FADE_DURATION = 300L // 淡入淡出时间（毫秒）
        const val MIN_BUFFER_MS = 15000L // 最小缓冲时间
        const val MAX_BUFFER_MS = 50000L // 最大缓冲时间
    }
    
    // ==================== 动画配置 ====================
    object AnimationConfig {
        const val DURATION_SHORT = 200L
        const val DURATION_MEDIUM = 300L
        const val DURATION_LONG = 500L
    }
    
    // ==================== UI配置 ====================
    object UIConfig {
        const val CORNER_RADIUS_SMALL = 4
        const val CORNER_RADIUS_MEDIUM = 8
        const val CORNER_RADIUS_LARGE = 16
        const val SPACING_SMALL = 4
        const val SPACING_MEDIUM = 8
        const val SPACING_LARGE = 16
    }
    
    // ==================== 日志配置 ====================
    object LogConfig {
        const val TAG_DEFAULT = "NekoMusic"
        const val TAG_PLAYER = "NekoMusic-Player"
        const val TAG_UI = "NekoMusic-UI"
        const val TAG_API = "NekoMusic-API"
        const val TAG_CACHE = "NekoMusic-Cache"
    }
    
    // ==================== 权限配置 ====================
    object PermissionConfig {
        const val REQUEST_CODE_FLOATING_WINDOW = 1001
        const val REQUEST_CODE_STORAGE = 1002
        const val REQUEST_CODE_AUDIO = 1003
    }
    
    // ==================== 偏好设置配置 ====================
    object PrefConfig {
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME = "theme"
        /** 是否使用 Material You 动态取色（Android 12+ 有效） */
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_DESKTOP_LYRIC = "desktop_lyric_enabled"
        const val KEY_CACHE = "cache_enabled"
        const val KEY_FOCUS_LOCK = "focus_lock_enabled"
        /** USB DAC 独占：固定 USB 音频输出并请求独占媒体音频焦点。 */
        const val KEY_MUSIC_EXCLUSIVE = "music_exclusive_enabled"
        
        const val DEFAULT_LANGUAGE = "system"
        const val DEFAULT_THEME = "auto"
        const val DEFAULT_DYNAMIC_COLOR = true

        /** 液态玻璃：叠色/描边/高光强度倍率（乘在传入 GlassSurface 的 alpha 上） */
        const val KEY_LIQUID_GLASS_TINT = "liquid_glass_tint"
        const val KEY_LIQUID_GLASS_BLUR = "liquid_glass_blur"
        const val KEY_LIQUID_GLASS_LENS_HEIGHT = "liquid_glass_lens_h"
        const val KEY_LIQUID_GLASS_LENS_AMOUNT = "liquid_glass_lens_amt"
        const val DEFAULT_LIQUID_GLASS_STRENGTH = 1f

        /**
         * 是否启用 Kyant 硬件液态（录屏 + blur/lens）。false 时全局回退到 Material 3 实色界面。
         * 仅 Android 12+ 设置项可见；低版本始终使用 Material 3 回退。
         */
        const val KEY_LIQUID_GLASS_HARDWARE_EFFECTS = "liquid_glass_hardware_effects"
        const val DEFAULT_LIQUID_GLASS_HARDWARE_EFFECTS = true

        /** Material 3 模式下隐藏所有页面背景并使用纯色，保留各背景图片设置。默认开启。 */
        const val KEY_HIDE_CUSTOM_BACKGROUND_IN_MATERIAL3 =
            "hide_custom_background_in_material3"
        const val DEFAULT_HIDE_CUSTOM_BACKGROUND_IN_MATERIAL3 = true

        /** 播放页当前句歌词高亮色（ARGB）。未写入该键时跟随主题默认色。 */
        const val KEY_LYRIC_HIGHLIGHT_COLOR = "lyric_highlight_color_argb"

        /** 桌面歌词外观：文字色、逐字高亮色和背景透明度。 */
        const val KEY_DESKTOP_LYRIC_TEXT_COLOR = "desktop_lyric_text_color"
        const val KEY_DESKTOP_LYRIC_HIGHLIGHT_COLOR = "desktop_lyric_highlight_color"
        const val KEY_DESKTOP_LYRIC_BACKGROUND_ALPHA = "desktop_lyric_background_alpha"

        /** 播放页歌词样式。字号为 0 时按屏幕宽度使用默认值。 */
        const val KEY_LYRIC_FONT_SIZE = "lyric_style_font_size_sp"
        const val KEY_LYRIC_LINE_SPACING = "lyric_style_line_spacing_dp"
        const val KEY_LYRIC_ACTIVE_ALPHA = "lyric_style_active_alpha"
        const val KEY_LYRIC_INACTIVE_ALPHA = "lyric_style_inactive_alpha"
        const val KEY_LYRIC_SCALE_CURRENT = "lyric_style_scale_current"
        const val KEY_LYRIC_GLOW = "lyric_style_glow"
        const val KEY_LYRIC_KARAOKE = "lyric_style_karaoke"
        const val KEY_LYRIC_SMOOTH_SCROLL = "lyric_style_smooth_scroll"
        const val KEY_LYRIC_CENTER_TEXT = "lyric_style_center_text"
        const val KEY_LYRIC_SHOW_TRANSLATION = "lyric_style_show_translation"
        const val KEY_LYRIC_SHOW_ROMANIZATION = "lyric_style_show_romanization"
        const val KEY_LYRIC_WORD_FADE_WIDTH = "lyric_style_word_fade_width"
        const val KEY_LYRIC_HIDE_PASSED_LINES = "lyric_style_hide_passed_lines"
        const val KEY_LYRIC_BACKGROUND_ALWAYS_BELOW = "lyric_style_background_always_below"
        const val KEY_LYRIC_OBSCENE_MASK_MODE = "lyric_style_obscene_mask_mode"
        const val KEY_LYRIC_ALIGN_POSITION = "lyric_style_align_position"
        const val KEY_LYRIC_DISTANCE_BLUR = "lyric_style_distance_blur"
        const val KEY_LYRIC_SPRING_STRENGTH = "lyric_style_spring_strength"
        const val KEY_LYRIC_SPRING_DAMPING = "lyric_style_spring_damping"

        /** 播放页轻量静态歌词背景，不进行图像采样或逐帧渲染。 */
        const val KEY_LYRIC_STATIC_BACKGROUND = "lyric_static_background_enabled"

        /** @deprecated 已迁移至 [KEY_CUSTOM_BG_SUB_PAGE] */
        const val KEY_CUSTOM_PAGE_BACKGROUND = "custom_page_background_enabled"

        const val KEY_CUSTOM_BG_SUB_PAGE = "custom_bg_enabled_sub_page"
        const val KEY_CUSTOM_BG_HOME = "custom_bg_enabled_home"
        const val KEY_CUSTOM_BG_MINE_HEADER = "custom_bg_enabled_mine_header"
        const val KEY_CUSTOM_BG_MY_PLAYLISTS = "custom_bg_enabled_my_playlists"
    }
}
