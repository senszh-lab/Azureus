package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueContainer
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TextDisabled
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutAzureusScreen(
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val metadata = remember(context) { loadAzureusProjectMetadata(context) }
    val externalLinks = remember { configuredAboutLinks() }
    var showLicensesSheet by remember { mutableStateOf(false) }

    val showHeaderTitle by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140
        }
    }

    val logoScale = remember { Animatable(1f) }
    val logoGlowAlpha = remember { Animatable(0f) }

    val copyToClipboard: (label: String, text: String, feedback: String) -> Unit = { label, text, feedback ->
        try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            manager?.setPrimaryClip(ClipData.newPlainText(label, text))
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onNotify(feedback)
        } catch (_: Exception) {
            onNotify(context.getString(R.string.about_copy_failed))
        }
    }

    val onLogoTap: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            launch {
                logoScale.snapTo(1f)
                logoScale.animateTo(0.92f, animationSpec = tween(durationMillis = 85))
                logoScale.animateTo(
                    targetValue = 1.04f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
                logoScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            launch {
                logoGlowAlpha.snapTo(0f)
                logoGlowAlpha.animateTo(0.55f, animationSpec = tween(durationMillis = 160))
                logoGlowAlpha.animateTo(0f, animationSpec = tween(durationMillis = 620))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("about_azureus_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Minimal translucent-style navigation bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .height(56.dp)
                .padding(horizontal = 8.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .testTag("about_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showHeaderTitle,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140)),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        if (showHeaderTitle) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = 20.dp,
                bottom = 48.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 1. HERO SECTION
            item(key = "about_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onLogoTap,
                            )
                            .testTag("about_logo_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Subtle sapphire pulse triggered exclusively on logo tap
                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .alpha(logoGlowAlpha.value)
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            SapphireBlue.copy(alpha = 0.45f),
                                            Color.Transparent,
                                        ),
                                    ),
                                    shape = CircleShape,
                                ),
                        )
                        Image(
                            painter = painterResource(id = R.drawable.azureus_icon_fg),
                            contentDescription = stringResource(R.string.cd_app_logo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(92.dp)
                                .scale(logoScale.value)
                                .clip(RoundedCornerShape(22.dp))
                                .border(
                                    width = 0.75.dp,
                                    color = SurfaceBorderStrong.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(22.dp),
                                ),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 36.sp,
                            letterSpacing = (-1.0).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.titleSmall.copy(
                            letterSpacing = 0.4.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = SapphireBlue,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.about_hero_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    val versionPillText = stringResource(
                        R.string.about_version_build_inline,
                        metadata.versionName,
                        metadata.buildNumber,
                    )
                    Surface(
                        onClick = {
                            copyToClipboard(
                                "Azureus Version",
                                "Azureus ${metadata.versionName} (${metadata.buildNumber})",
                                context.getString(R.string.about_copied_version),
                            )
                        },
                        shape = RoundedCornerShape(50),
                        color = SurfaceCard,
                        modifier = Modifier
                            .border(0.5.dp, SurfaceHairline, RoundedCornerShape(50))
                            .testTag("about_hero_version_pill"),
                    ) {
                        Text(
                            text = versionPillText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                                letterSpacing = 0.3.sp,
                            ),
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            // 2. ABOUT AZUREUS EDITORIAL DESCRIPTION
            item(key = "about_description") {
                HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.about_editorial_p1),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.about_editorial_p2),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // PROJECT CREDIT (Exact text & placement: below description, above technical sections)
            item(key = "about_project_credit") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(1.dp)
                            .background(SapphireBlue.copy(alpha = 0.55f)),
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.about_project_credit),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.6.sp,
                        ),
                        color = TextSecondary.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("about_project_credit"),
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                }
            }

            // 3. CORE FEATURES (Minimal flat hairline list)
            item(key = "about_core_features") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AboutSectionHeader(title = stringResource(R.string.about_section_features))
                    AZUREUS_CORE_FEATURES.forEachIndexed { index, feature ->
                        FeatureListRow(
                            feature = feature,
                            showDivider = index < AZUREUS_CORE_FEATURES.lastIndex,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(34.dp))
            }

            // 4. TECHNOLOGY & CREDITS
            item(key = "about_technology") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AboutSectionHeader(title = stringResource(R.string.about_section_technology))
                    AZUREUS_TECHNOLOGIES.forEachIndexed { index, tech ->
                        TechnologyListRow(
                            item = tech,
                            showDivider = true,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clickable { showLicensesSheet = true }
                            .testTag("about_licenses_button"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = SapphireBlue,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.about_third_party_licenses),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(
                                R.string.cd_chevron,
                                stringResource(R.string.about_third_party_licenses),
                            ),
                            tint = TextTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(34.dp))
            }

            // 5. PROJECT INFORMATION (Dynamic BuildConfig / PackageManager values)
            item(key = "about_project_info") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AboutSectionHeader(title = stringResource(R.string.about_section_project_info))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceCard)
                            .border(0.5.dp, SurfaceHairline, RoundedCornerShape(14.dp)),
                    ) {
                        ProjectInfoRow(
                            label = stringResource(R.string.about_info_version),
                            value = metadata.versionName,
                            copyable = true,
                            onClick = {
                                copyToClipboard(
                                    "Azureus Version",
                                    "${metadata.versionName} (${metadata.buildNumber})",
                                    context.getString(R.string.about_copied_version),
                                )
                            },
                            testTag = "about_copy_version",
                        )
                        ProjectInfoRow(
                            label = stringResource(R.string.about_info_build),
                            value = metadata.buildNumber.toString(),
                            copyable = true,
                            onClick = {
                                copyToClipboard(
                                    "Azureus Build Number",
                                    metadata.buildNumber.toString(),
                                    context.getString(R.string.about_copied_build),
                                )
                            },
                            testTag = "about_copy_build",
                        )
                        ProjectInfoRow(
                            label = stringResource(R.string.about_info_package),
                            value = metadata.packageName,
                            copyable = true,
                            onClick = {
                                copyToClipboard(
                                    "Azureus Package Name",
                                    metadata.packageName,
                                    context.getString(R.string.about_copied_package),
                                )
                            },
                            testTag = "about_copy_package",
                        )
                        ProjectInfoRow(
                            label = stringResource(R.string.about_info_min_android),
                            value = metadata.minAndroidLabel,
                            copyable = false,
                            showDivider = false,
                            onClick = null,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.about_tap_to_copy_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // 6. EXTERNAL LINKS (Only rendered when real URLs are configured)
            if (externalLinks.isNotEmpty()) {
                item(key = "about_links") {
                    Spacer(modifier = Modifier.height(34.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AboutSectionHeader(title = stringResource(R.string.about_section_links))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceCard)
                                .border(0.5.dp, SurfaceHairline, RoundedCornerShape(14.dp)),
                        ) {
                            externalLinks.forEachIndexed { index, link ->
                                ExternalLinkRow(
                                    link = link,
                                    showDivider = index < externalLinks.lastIndex,
                                    onClick = {
                                        val opened = openExternalUri(context, link.uri)
                                        if (!opened) {
                                            onNotify(context.getString(R.string.about_link_open_failed))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Minimal closing footer
            item(key = "about_footer") {
                Spacer(modifier = Modifier.height(44.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.4.sp),
                        color = TextTertiary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextDisabled,
                    )
                }
            }
        }
    }

    if (showLicensesSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLicensesSheet = false },
            sheetState = sheetState,
            containerColor = SurfaceCard,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            ThirdPartyLicensesSheetContent(onDismiss = { showLicensesSheet = false })
        }
    }
}

@Composable
private fun AboutSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
        color = TextTertiary,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
private fun FeatureListRow(
    feature: AboutFeatureItem,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = feature.icon,
                contentDescription = null,
                tint = if (feature.comingSoon) TextTertiary else SapphireBlue,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = feature.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (feature.comingSoon) {
                    TextSecondary
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (feature.comingSoon) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SapphireBlueContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = stringResource(R.string.about_coming_soon),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp),
                        color = SapphireBlue,
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
        }
    }
}

@Composable
private fun TechnologyListRow(
    item: AboutTechnologyItem,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = item.role,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = item.version,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = TextSecondary,
                maxLines = 1,
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
        }
    }
}

@Composable
private fun ProjectInfoRow(
    label: String,
    value: String,
    copyable: Boolean,
    showDivider: Boolean = true,
    onClick: (() -> Unit)?,
    testTag: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val baseModifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)

        Row(
            modifier = baseModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (copyable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.about_copy_cd, label),
                        tint = TextTertiary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun ExternalLinkRow(
    link: AboutExternalLink,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("about_link_${link.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = link.icon,
                contentDescription = null,
                tint = SapphireBlue,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = link.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = link.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.about_open_link_cd, link.label),
                tint = TextTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = SurfaceHairline,
                modifier = Modifier.padding(start = 50.dp),
            )
        }
    }
}

@Composable
private fun ThirdPartyLicensesSheetContent(onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp)
            .testTag("about_licenses_sheet"),
    ) {
        Text(
            text = stringResource(R.string.about_third_party_licenses),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.about_licenses_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(AZUREUS_THIRD_PARTY_LICENSES.size) { index ->
                val entry = AZUREUS_THIRD_PARTY_LICENSES[index]
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = entry.libraryName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${entry.licenseName} • © ${entry.copyrightHolder}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SapphireBlue,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = entry.summary,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                        color = TextSecondary,
                    )
                    if (index < AZUREUS_THIRD_PARTY_LICENSES.lastIndex) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = SurfaceHairline)
                    }
                }
            }
            item(key = "apache_summary") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = APACHE_2_SHORT_TEXT,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = TextTertiary,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            onClick = onDismiss,
            shape = RoundedCornerShape(12.dp),
            color = SapphireBlueContainer,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("about_licenses_close"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.settings_dismiss),
                    style = MaterialTheme.typography.labelLarge,
                    color = SapphireBlue,
                )
            }
        }
    }
}
