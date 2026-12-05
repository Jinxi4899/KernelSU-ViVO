package me.weishu.kernelsu.ui.util

import android.content.Context
import android.content.res.Configuration
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.weishu.kernelsu.data.repository.SettingsRepository
import me.weishu.kernelsu.ui.theme.ColorMode

@Serializable
data class AdaptiveThemeVariantState(
    val data: ThemeVariantData,
    val backgroundPath: String = "",
    val cardBackgroundPath: String = "",
    val stickers: List<HomeCardSticker> = emptyList(),
)

@Serializable
data class AdaptiveThemeState(
    val light: AdaptiveThemeVariantState,
    val dark: AdaptiveThemeVariantState,
) {
    fun variant(dark: Boolean): AdaptiveThemeVariantState = if (dark) this.dark else light
}

@Serializable
data class AdaptiveThemeDraft(
    val light: AdaptiveThemeVariantState? = null,
    val dark: AdaptiveThemeVariantState? = null,
) {
    val complete: Boolean
        get() = light != null && dark != null

    fun variant(dark: Boolean): AdaptiveThemeVariantState? = if (dark) this.dark else light
}

/** Effective light/dark mode for adaptive variant selection (forced mode wins over the system). */
fun isEffectiveDarkMode(context: Context, repo: SettingsRepository): Boolean {
    val mode = ColorMode.fromValue(repo.themeMode)
    val systemDark = context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return mode.isDark || (mode.isSystem && systemDark)
}

/**
 * Owns the adaptive theme binding. Both variants are stored once at import time; switching the
 * system mode only swaps the active settings and image paths, so no image is copied again.
 */
object AdaptiveThemeStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(repo: SettingsRepository): AdaptiveThemeState? {
        val raw = repo.adaptiveThemeJson
        if (raw.isBlank()) return null
        return runCatching {
            json.decodeFromString(AdaptiveThemeState.serializer(), raw)
        }.getOrNull()
    }

    fun save(repo: SettingsRepository, state: AdaptiveThemeState) {
        repo.adaptiveThemeJson = json.encodeToString(AdaptiveThemeState.serializer(), state)
    }

    fun clear(repo: SettingsRepository) {
        repo.adaptiveThemeJson = ""
        repo.adaptiveAppliedMode = -1
    }

    fun isActive(repo: SettingsRepository): Boolean = load(repo) != null

    fun loadDraft(repo: SettingsRepository): AdaptiveThemeDraft? {
        val raw = repo.adaptiveDraftJson
        if (raw.isBlank()) return null
        return runCatching {
            json.decodeFromString(AdaptiveThemeDraft.serializer(), raw)
        }.getOrNull()
    }

    fun saveDraft(repo: SettingsRepository, draft: AdaptiveThemeDraft) {
        repo.adaptiveDraftJson = json.encodeToString(AdaptiveThemeDraft.serializer(), draft)
    }

    private fun clearDraft(repo: SettingsRepository) {
        repo.adaptiveDraftJson = ""
    }

    fun exportPayload(repo: SettingsRepository): ThemePackageAdaptiveExport? {
        val draft = loadDraft(repo)?.takeIf { it.complete }
        val state = if (draft != null) {
            AdaptiveThemeState(
                light = draft.light ?: return null,
                dark = draft.dark ?: return null,
            )
        } else {
            load(repo) ?: return null
        }
        fun variant(value: AdaptiveThemeVariantState): ThemePackageVariantExport =
            ThemePackageVariantExport(
                data = value.data,
                backgroundFile = if (value.data.hasBackground == true) {
                    File(value.backgroundPath).takeIf { it.isFile }
                } else {
                    null
                },
                cardBackgroundFile = if (value.data.hasCardBackground == true) {
                    File(value.cardBackgroundPath).takeIf { it.isFile }
                } else {
                    null
                },
                cardStickerFiles = value.stickers
                    .map { File(it.path) }
                    .filter { it.isFile },
            )
        return ThemePackageAdaptiveExport(
            light = variant(state.light),
            dark = variant(state.dark),
        )
    }

    /**
     * Applies the settings half selected by the current system mode. Mode switches pass
     * [includeChrome] = false: the chrome, gesture and module display settings are global user
     * choices captured at apply time, and silently rewriting them on every light/dark flip would
     * revert whatever the user changed on the appearance page afterwards.
     */
    suspend fun apply(
        repo: SettingsRepository,
        variant: AdaptiveThemeVariantState,
        includeChrome: Boolean = true,
    ) {
        val data = variant.data

        data.miuixMonet?.let { repo.miuixMonet = it }
        if (data.themeMode != null) {
            val currentMode = ColorMode.fromValue(repo.themeMode)
            // Follow the system when the user has not forced a light/dark app mode. A forced mode
            // is kept so the caller can select the matching adaptive half without a feedback loop.
            if (currentMode.isSystem) {
                val monet = data.miuixMonet ?: repo.miuixMonet
                repo.themeMode = if (monet) ColorMode.MONET_SYSTEM.value else ColorMode.SYSTEM.value
            }
        }
        data.keyColor?.let { repo.keyColor = it }
        data.colorStyle
            ?.takeIf { runCatching { com.materialkolor.PaletteStyle.valueOf(it) }.isSuccess }
            ?.let { repo.colorStyle = it }
        data.colorSpec
            ?.takeIf { runCatching { com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.valueOf(it) }.isSuccess }
            ?.let { repo.colorSpec = it }

        data.cardBackgroundAlphaPercent?.let {
            repo.cardBackgroundAlphaPercent = it.coerceIn(ImageStorage.CARD_ALPHA_MIN, ImageStorage.CARD_ALPHA_MAX)
        }
        data.customBackgroundBlurPercent?.let {
            repo.customBackgroundBlurPercent = it.coerceIn(
                ImageStorage.BACKGROUND_BLUR_PERCENT_MIN,
                ImageStorage.BACKGROUND_BLUR_PERCENT_MAX,
            )
        }
        data.customBackgroundScrimPercent?.let {
            repo.customBackgroundScrimPercent = it.coerceIn(
                ImageStorage.BACKGROUND_SCRIM_MIN,
                ImageStorage.BACKGROUND_SCRIM_MAX,
            )
        }

        data.hideHomeCardDecoration?.let { repo.hideHomeCardDecoration = it }
        data.hideHomeCardStatusText?.let { repo.hideHomeCardStatusText = it }
        data.homeLayout?.let {
            repo.homeLayout = HomeLayout.fromValue(it).value
        }
        data.homeStatusAlignment?.let {
            repo.homeStatusAlignment = HomeStatusAlignment.fromValue(it).value
        }
        data.homeStatusScale?.let {
            repo.homeStatusScale = HomeStatusStyle.coerceScale(it)
        }
        data.homePillScale?.let {
            repo.homePillScale = HomeStatusStyle.coercePillScale(it)
        }
        data.homeStatusWidthFraction?.let {
            repo.homeStatusWidthFraction = HomeStatusStyle.coerceWidth(it)
        }
        data.homeCardImageStyle?.let {
            repo.homeCardImageStyle = HomeCardImageStyle.fromValue(it).value
        }
        data.showHomeCardImageWithoutBackground?.let {
            repo.showHomeCardImageWithoutBackground = it
        }

        if (includeChrome) {
            data.uiMode
                ?.takeIf { it == "miuix" || it == "material" }
                ?.let { repo.uiMode = it }
            data.enableFloatingBottomBar?.let { repo.enableFloatingBottomBar = it }
            data.enableFloatingBottomBarBlur?.let { repo.enableFloatingBottomBarBlur = it }
            data.enableNavigationBadge?.let { repo.enableNavigationBadge = it }
            data.enablePredictiveBack?.let { repo.enablePredictiveBack = it }
            data.enableSwipeDismiss?.let { repo.enableSwipeDismiss = it }
            data.enableBlur?.let { repo.enableBlur = it }
            data.enableProgressiveBlur?.let { repo.enableProgressiveBlur = it }
            data.pagerInterceptionMode?.let { repo.pagerInterceptionMode = it.coerceIn(0, 2) }
            data.pageScale?.let { repo.pageScale = it.coerceIn(0.8f, 1.1f) }
            data.moduleDescriptionMaxLines?.let { repo.moduleDescriptionMaxLines = it.coerceIn(1, 5) }
        }

        if (data.hasBackground != null) {
            val target = if (data.hasBackground) {
                variant.backgroundPath.takeIf { it.isNotBlank() && File(it).isFile }.orEmpty()
            } else {
                ""
            }
            repo.useSystemWallpaper = false
            if (repo.customBackgroundUri != target) {
                repo.customBackgroundUri = target
                repo.customBackgroundUpdatedAt = System.currentTimeMillis()
            }
        }
        if (data.hasCardBackground != null) {
            repo.homeCardImagePath = if (data.hasCardBackground) {
                variant.cardBackgroundPath.takeIf { it.isNotBlank() && File(it).isFile }.orEmpty()
            } else {
                ""
            }
        }
        if (data.homeCardStickerTransforms != null) {
            repo.homeCardStickers = variant.stickers
                .filter { File(it.path).isFile }
                .take(HomeCardSticker.MAX_COUNT)
        }
    }

    /**
     * Re-applies the variant when the system switched. Returns true when settings changed.
     * The applied-mode marker avoids writing preferences on every recomposition.
     */
    suspend fun sync(repo: SettingsRepository, dark: Boolean): Boolean {
        val state = load(repo) ?: return false
        val mode = if (dark) 1 else 0
        if (repo.adaptiveAppliedMode == mode) return false
        apply(repo, state.variant(dark), includeChrome = false)
        repo.adaptiveAppliedMode = mode
        return true
    }

    /**
     * Capture the current appearance into the light/dark draft half. The caller owns the UI
     * state; the store owns image staging and draft persistence (SukiSU captureAdaptiveDraft).
     */
    suspend fun captureDraft(
        context: Context,
        repo: SettingsRepository,
        dark: Boolean,
    ): Result<AdaptiveThemeDraft> = withContext(Dispatchers.IO) {
        runCatching {
            val variant = buildDraftVariant(context, repo, dark)
                ?: error("Could not capture the appearance")
            val current = loadDraft(repo) ?: AdaptiveThemeDraft()
            val updated = if (dark) current.copy(dark = variant) else current.copy(light = variant)
            saveDraft(repo, updated)
            updated
        }
    }

    /** Promote both draft halves and activate the matching one (SukiSU applyAdaptiveDraft). */
    suspend fun applyDraft(
        context: Context,
        repo: SettingsRepository,
    ): Result<AdaptiveThemeState> = withContext(Dispatchers.IO) {
        runCatching {
            val draft = loadDraft(repo) ?: error("Adaptive draft is missing")
            require(draft.complete) { "Adaptive draft is incomplete" }
            val light = promoteDraftVariant(context, draft.light, dark = false)
                ?: error("Could not promote the light variant")
            val dark = promoteDraftVariant(context, draft.dark, dark = true)
                ?: error("Could not promote the dark variant")
            val state = AdaptiveThemeState(light = light, dark = dark)
            save(repo, state)
            val useDark = isEffectiveDarkMode(context, repo)
            apply(repo, state.variant(useDark))
            repo.adaptiveAppliedMode = if (useDark) 1 else 0
            state
        }
    }

    /** Clear the draft JSON and its staged images (SukiSU clearAdaptiveDraft). */
    suspend fun discardDraft(
        context: Context,
        repo: SettingsRepository,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            clearDraft(repo)
            ImageStorage.clearAdaptiveBackground(context, dark = false, draft = true)
            ImageStorage.clearAdaptiveBackground(context, dark = true, draft = true)
            ImageStorage.clearAdaptiveHomeCardImage(context, dark = false, draft = true)
            ImageStorage.clearAdaptiveHomeCardImage(context, dark = true, draft = true)
            ImageStorage.clearAdaptiveHomeCardStickers(context, dark = false, draft = true)
            ImageStorage.clearAdaptiveHomeCardStickers(context, dark = true, draft = true)
            Unit
        }
    }

    private suspend fun buildDraftVariant(
        context: Context,
        repo: SettingsRepository,
        dark: Boolean,
    ): AdaptiveThemeVariantState? = withContext(Dispatchers.IO) {
        runCatching {
            val backgroundSource = when {
                repo.useSystemWallpaper ->
                    ImageStorage.systemWallpaperFile(context).takeIf { it.isFile }

                repo.customBackgroundUri.isNotBlank() ->
                    File(repo.customBackgroundUri).takeIf { it.isFile }

                else -> null
            }
            val backgroundPath = if (backgroundSource != null) {
                val staged = ImageStorage.stageFile(context, backgroundSource)
                    ?: error("Could not stage the background")
                ImageStorage.replaceAdaptiveBackground(
                    context,
                    File(staged),
                    dark,
                    draft = true,
                ) ?: error("Could not save the background")
            } else {
                ImageStorage.clearAdaptiveBackground(context, dark, draft = true)
                ""
            }

            val cardSource = repo.homeCardImagePath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            val cardPath = if (cardSource != null) {
                val staged = ImageStorage.stageFile(context, cardSource)
                    ?: error("Could not stage the card image")
                ImageStorage.replaceAdaptiveHomeCardImage(
                    context,
                    File(staged),
                    dark,
                    draft = true,
                ) ?: error("Could not save the card image")
            } else {
                ImageStorage.clearAdaptiveHomeCardImage(context, dark, draft = true)
                ""
            }

            ImageStorage.clearAdaptiveHomeCardStickers(context, dark, draft = true)
            val stickers = repo.homeCardStickers.mapIndexedNotNull { index, sticker ->
                val source = File(sticker.path).takeIf { it.isFile }
                    ?: return@mapIndexedNotNull null
                val staged = ImageStorage.stageFile(context, source)
                    ?: return@mapIndexedNotNull null
                ImageStorage.importAdaptiveHomeCardSticker(
                    context,
                    File(staged),
                    dark,
                    index,
                    draft = true,
                )?.let { path ->
                    HomeCardSticker(path = path, transform = sticker.transform.coerced())
                }
            }.take(HomeCardSticker.MAX_COUNT)

            AdaptiveThemeVariantState(
                data = ThemeVariantData(
                    themeMode = repo.themeMode,
                    miuixMonet = repo.miuixMonet,
                    keyColor = repo.keyColor,
                    colorStyle = repo.colorStyle,
                    colorSpec = repo.colorSpec,
                    cardBackgroundAlphaPercent = repo.cardBackgroundAlphaPercent,
                    customBackgroundBlurPercent = repo.customBackgroundBlurPercent,
                    customBackgroundScrimPercent = repo.customBackgroundScrimPercent,
                    hasBackground = backgroundPath.isNotEmpty(),
                    hasCardBackground = cardPath.isNotEmpty(),
                    hideHomeCardStatusText = repo.hideHomeCardStatusText,
                    hideHomeCardDecoration = repo.hideHomeCardDecoration,
                    homeCardStickerTransforms = stickers.map { it.transform },
                    homeLayout = repo.homeLayout,
                    homeStatusAlignment = repo.homeStatusAlignment,
                    homeStatusScale = repo.homeStatusScale,
                    homePillScale = repo.homePillScale,
                    homeStatusWidthFraction = repo.homeStatusWidthFraction,
                    homeCardImageStyle = repo.homeCardImageStyle,
                    showHomeCardImageWithoutBackground = repo.showHomeCardImageWithoutBackground,
                    uiMode = repo.uiMode,
                    enableFloatingBottomBar = repo.enableFloatingBottomBar,
                    enableFloatingBottomBarBlur = repo.enableFloatingBottomBarBlur,
                    enableNavigationBadge = repo.enableNavigationBadge,
                    enablePredictiveBack = repo.enablePredictiveBack,
                    enableSwipeDismiss = repo.enableSwipeDismiss,
                    enableBlur = repo.enableBlur,
                    enableProgressiveBlur = repo.enableProgressiveBlur,
                    pagerInterceptionMode = repo.pagerInterceptionMode,
                    pageScale = repo.pageScale,
                    moduleDescriptionMaxLines = repo.moduleDescriptionMaxLines,
                ),
                backgroundPath = backgroundPath,
                cardBackgroundPath = cardPath,
                stickers = stickers,
            )
        }.getOrNull()
    }

    private suspend fun promoteDraftVariant(
        context: Context,
        variant: AdaptiveThemeVariantState?,
        dark: Boolean,
    ): AdaptiveThemeVariantState? = withContext(Dispatchers.IO) {
        if (variant == null) return@withContext null
        runCatching {
            val backgroundSource = variant.backgroundPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            check(variant.data.hasBackground != true || backgroundSource != null) {
                "Draft background is missing"
            }
            val backgroundPath = backgroundSource
                ?.let { ImageStorage.stageFile(context, it) }
                ?.let { staged ->
                    ImageStorage.replaceAdaptiveBackground(context, File(staged), dark)
                }
                ?: run {
                    ImageStorage.clearAdaptiveBackground(context, dark)
                    ""
                }
            val cardSource = variant.cardBackgroundPath
                .takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf { file -> file.isFile } }
            check(variant.data.hasCardBackground != true || cardSource != null) {
                "Draft card background is missing"
            }
            val cardPath = cardSource
                ?.let { ImageStorage.stageFile(context, it) }
                ?.let { staged ->
                    ImageStorage.replaceAdaptiveHomeCardImage(context, File(staged), dark)
                }
                ?: run {
                    ImageStorage.clearAdaptiveHomeCardImage(context, dark)
                    ""
                }
            ImageStorage.clearAdaptiveHomeCardStickers(context, dark)
            val stickers = variant.stickers.mapIndexedNotNull { index, sticker ->
                val staged = ImageStorage.stageFile(context, File(sticker.path))
                    ?: return@mapIndexedNotNull null
                ImageStorage.importAdaptiveHomeCardSticker(
                    context,
                    File(staged),
                    dark,
                    index,
                )?.let { path -> HomeCardSticker(path = path, transform = sticker.transform) }
            }
            AdaptiveThemeVariantState(
                data = variant.data.copy(
                    hasBackground = backgroundPath.isNotEmpty(),
                    hasCardBackground = cardPath.isNotEmpty(),
                    homeCardStickerTransforms = stickers.map { it.transform },
                ),
                backgroundPath = backgroundPath,
                cardBackgroundPath = cardPath,
                stickers = stickers,
            )
        }.getOrNull()
    }
}
