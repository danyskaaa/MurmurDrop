package com.example.voiceflow.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropButton
import com.example.voiceflow.ui.drop.DropButtonKind
import com.example.voiceflow.ui.drop.DropMark
import com.example.voiceflow.ui.drop.DropPillShape
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.dropPage
import com.example.voiceflow.ui.drop.settleSpring
import com.example.voiceflow.ui.settings.SettingsViewModel
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STEP_COUNT = 4
internal const val STEP_PERMISSIONS = 1
internal const val STEP_KEY = 2

/**
 * Four-step guide: how it works, permissions, API key, try it. Shown on first launch and from
 * "Setup guide" in settings ([replay]). Nothing blocks: every step can be skipped or revisited.
 */
@Composable
fun OnboardingScreen(viewModel: SettingsViewModel, replay: Boolean, onDone: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pager = rememberPagerState { STEP_COUNT }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val goTo: (Int) -> Unit = { page ->
        focus.clearFocus()
        scope.launch {
            pager.animateScrollToPage(page, animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    // Permissions are granted in system screens (or split screen): keep the checkmarks live.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.refreshPermissions()
                delay(1_000)
            }
        }
    }
    LaunchedEffect(pager.settledPage) { focus.clearFocus() }
    BackHandler(enabled = pager.currentPage > 0 || replay) {
        if (pager.currentPage > 0) goTo(pager.currentPage - 1) else onDone()
    }

    Column(
        Modifier
            .fillMaxSize()
            .dropPage()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DropMark(Modifier.size(14.dp, 20.dp))
            Spacer(Modifier.width(8.dp))
            DropText("MurmurDrop", style = Drop.type.heading, color = Drop.colors.inkSoft)
            Spacer(Modifier.weight(1f))
            DropButton(if (replay) "Close" else "Skip", onClick = onDone, kind = DropButtonKind.Quiet)
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val away = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                        alpha = 1f - 0.5f * away
                        scaleX = 1f - 0.06f * away
                        scaleY = 1f - 0.06f * away
                    }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (page) {
                    0 -> HowItWorksStep()
                    STEP_PERMISSIONS -> PermissionsStep(state, viewModel::refreshPermissions)
                    STEP_KEY -> ApiKeyStep(state, viewModel)
                    else -> TryItStep(state, onGoTo = goTo)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageDots(pager.currentPage)
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(visible = pager.currentPage > 0, enter = fadeIn(), exit = fadeOut()) {
                DropButton("Back", onClick = { goTo(pager.currentPage - 1) }, kind = DropButtonKind.Quiet)
            }
            Spacer(Modifier.width(8.dp))
            val last = pager.currentPage == STEP_COUNT - 1
            DropButton(
                onClick = { if (last) onDone() else goTo(pager.currentPage + 1) },
                modifier = Modifier.height(48.dp),
            ) {
                AnimatedContent(last, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "next") {
                    DropText(if (it) "Finish" else "Next", style = Drop.type.label)
                }
            }
        }
    }
}

@Composable
private fun PageDots(current: Int) {
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "Step ${current + 1} of $STEP_COUNT" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(STEP_COUNT) { i ->
            val width by animateDpAsState(if (i == current) 24.dp else 8.dp, settleSpring(), label = "dot")
            val color by animateColorAsState(
                if (i == current) Drop.colors.accent else Drop.colors.line,
                label = "dotColor",
            )
            Box(Modifier.size(width.coerceAtLeast(8.dp), 8.dp).background(color, DropPillShape))
        }
    }
}
