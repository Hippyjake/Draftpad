package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSyntaxColors
import com.example.viewmodel.GraphData
import com.example.viewmodel.GraphNode
import com.example.viewmodel.LibraryUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private data class Vec2(val x: Float, val y: Float)

@Composable
fun GraphScreen(
    state: LibraryUiState,
    onToggleShowOrphans: () -> Unit,
    onSelectCollectionFilter: (String?) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val syntax = LocalSyntaxColors.current
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val graph = state.graphData

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selectedNodeId by remember { mutableStateOf<String?>(null) }

    // Precompute stabilized force-directed positions off main thread with smooth radial settle animation
    var nodePositions by remember { mutableStateOf<Map<String, Vec2>>(emptyMap()) }
    val settleProgress = remember { Animatable(0f) }

    LaunchedEffect(graph.nodes, graph.edges) {
        if (graph.nodes.isEmpty()) {
            nodePositions = emptyMap()
            return@LaunchedEffect
        }
        val computed = withContext(Dispatchers.Default) {
            computeForceLayout(graph)
        }
        nodePositions = computed
        settleProgress.snapTo(0.25f)
        settleProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessLow,
            ),
        )
        if (selectedNodeId != null && graph.nodes.none { it.id == selectedNodeId }) {
            selectedNodeId = null
        }
    }

    val selectedNode = remember(selectedNodeId, graph.nodes) {
        graph.nodes.firstOrNull { it.id == selectedNodeId }
    }
    val connectedIds = remember(selectedNodeId, graph.edges) {
        if (selectedNodeId == null) emptySet()
        else buildSet {
            add(selectedNodeId!!)
            graph.edges.forEach { e ->
                if (e.sourceId == selectedNodeId) add(e.targetId)
                if (e.targetId == selectedNodeId) add(e.sourceId)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Knowledge Graph",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colorScheme.primary,
                )
                Text(
                    text = "${graph.nodes.size} notes · ${graph.edges.size} wiki links",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onOpenQuickSwitcher,
                modifier = Modifier.testTag("graph_quick_switcher_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = "Quick switcher and commands",
                )
            }
            IconButton(
                onClick = {
                    scale = 1f
                    pan = Offset.Zero
                    selectedNodeId = null
                },
                modifier = Modifier.testTag("graph_reset_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CenterFocusStrong,
                    contentDescription = "Reset graph view",
                )
            }
        }

        // Filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.showOrphansInGraph,
                onClick = onToggleShowOrphans,
                label = { Text("Show Orphans") },
                modifier = Modifier.testTag("graph_orphans_chip"),
            )
            state.collections.keys.forEach { col ->
                FilterChip(
                    selected = state.graphCollectionFilter == col,
                    onClick = { onSelectCollectionFilter(col) },
                    label = { Text(col) },
                )
            }
        }

        // Interactive Graph Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colorScheme.surfaceContainerLow),
        ) {
            if (graph.nodes.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Hub,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "No notes to map yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Connect notes with [[wiki links]] to watch your knowledge graph grow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val labelSizePx = with(density) { 12.sp.toPx() }
                val labelColorArgb = colorScheme.onSurface.toArgb()
                val labelDimArgb = colorScheme.onSurfaceVariant.copy(alpha = 0.42f).toArgb()
                val baseEdgeColor = colorScheme.outlineVariant
                val activeEdgeColor = colorScheme.primary
                val ringColor = colorScheme.surface

                val textPaint = remember(labelSizePx) {
                    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = android.graphics.Paint.Align.CENTER
                        textSize = labelSizePx
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("knowledge_graph_canvas")
                        .pointerInput(Unit) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                scale = (scale * zoomChange).coerceIn(0.45f, 2.8f)
                                pan += panChange
                            }
                        }
                        .pointerInput(nodePositions, scale, pan) {
                            detectTapGestures { tap ->
                                val cx = size.width / 2f + pan.x
                                val cy = size.height / 2f + pan.y
                                var hit: String? = null
                                var bestDist = 48.dp.toPx()
                                graph.nodes.forEach { node ->
                                    val p = nodePositions[node.id] ?: return@forEach
                                    val sx = cx + p.x * scale
                                    val sy = cy + p.y * scale
                                    val d = hypot(tap.x - sx, tap.y - sy)
                                    if (d < bestDist) {
                                        bestDist = d
                                        hit = node.id
                                    }
                                }
                                selectedNodeId = if (hit == selectedNodeId) null else hit
                            }
                        },
                ) {
                    val cx = size.width / 2f + pan.x
                    val cy = size.height / 2f + pan.y

                    // Subtle editorial dot grid
                    val gridStep = 34.dp.toPx() * scale
                    if (gridStep >= 18f) {
                        val dotColor = baseEdgeColor.copy(alpha = 0.25f)
                        val startX = ((cx % gridStep) + gridStep) % gridStep
                        val startY = ((cy % gridStep) + gridStep) % gridStep
                        var x = startX
                        while (x < size.width) {
                            var y = startY
                            while (y < size.height) {
                                drawCircle(dotColor, radius = 1.6f, center = Offset(x, y))
                                y += gridStep
                            }
                            x += gridStep
                        }
                    }

                    // Edges
                    val expand = settleProgress.value
                    graph.edges.forEach { edge ->
                        val a = nodePositions[edge.sourceId] ?: return@forEach
                        val b = nodePositions[edge.targetId] ?: return@forEach
                        val highlighted = selectedNodeId != null &&
                            (edge.sourceId == selectedNodeId || edge.targetId == selectedNodeId)
                        val dimmed = selectedNodeId != null && !highlighted
                        drawLine(
                            color = when {
                                highlighted -> activeEdgeColor.copy(alpha = 0.92f)
                                dimmed -> baseEdgeColor.copy(alpha = 0.16f)
                                else -> baseEdgeColor.copy(alpha = 0.72f * expand)
                            },
                            start = Offset(cx + a.x * expand * scale, cy + a.y * expand * scale),
                            end = Offset(cx + b.x * expand * scale, cy + b.y * expand * scale),
                            strokeWidth = if (highlighted) 3.4f else 2f,
                            cap = StrokeCap.Round,
                        )
                    }

                    // Nodes + labels
                    graph.nodes.forEach { node ->
                        val p = nodePositions[node.id] ?: return@forEach
                        val screenPos = Offset(cx + p.x * expand * scale, cy + p.y * expand * scale)
                        val accent = syntax.collectionPalette[abs(node.collection.hashCode()) % syntax.collectionPalette.size]
                        val isSelected = node.id == selectedNodeId
                        val isDimmed = selectedNodeId != null && node.id !in connectedIds
                        val radius = ((12f + node.degree * 4.5f).coerceAtMost(28f)) * density.density * 0.85f * scale * (0.6f + 0.4f * expand)

                        // Halo ring for selected node
                        if (isSelected) {
                            drawCircle(
                                color = accent.copy(alpha = 0.22f),
                                radius = radius + 12.dp.toPx() * 0.7f,
                                center = screenPos,
                            )
                        }
                        drawCircle(
                            color = ringColor,
                            radius = radius + 2.5f,
                            center = screenPos,
                        )
                        drawCircle(
                            color = if (isDimmed) accent.copy(alpha = 0.28f) else accent,
                            radius = radius,
                            center = screenPos,
                        )
                        if (isSelected) {
                            drawCircle(
                                color = activeEdgeColor,
                                radius = radius + 4f,
                                center = screenPos,
                                style = Stroke(width = 3f),
                            )
                        }

                        // Label
                        val shortLabel = if (node.title.length > 22) node.title.take(20) + "…" else node.title
                        textPaint.color = if (isDimmed) labelDimArgb else labelColorArgb
                        drawContext.canvas.nativeCanvas.drawText(
                            shortLabel,
                            screenPos.x,
                            screenPos.y + radius + labelSizePx + 6f,
                            textPaint,
                        )
                    }
                }
            }

            // Bottom Preview Card on Node Tap
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedNode != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(14.dp),
            ) {
                selectedNode?.let { node ->
                    val accent = syntax.collectionPalette[abs(node.collection.hashCode()) % syntax.collectionPalette.size]
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colorScheme.surface,
                        tonalElevation = 4.dp,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = node.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "${node.collection} · ${node.backlinkCount} backlinks · ${node.outgoingCount} outgoing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { onOpenNote(node.id) },
                                modifier = Modifier.testTag("graph_open_node_button"),
                            ) {
                                Text("Open")
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

private fun computeForceLayout(graph: GraphData): Map<String, Vec2> {
    val n = graph.nodes.size
    if (n == 0) return emptyMap()
    if (n == 1) return mapOf(graph.nodes[0].id to Vec2(0f, 0f))

    val ids = graph.nodes.map { it.id }
    val posX = FloatArray(n)
    val posY = FloatArray(n)
    val dispX = FloatArray(n)
    val dispY = FloatArray(n)
    val indexById = ids.withIndex().associate { it.value to it.index }

    // Initial circular distribution for deterministic layout
    val initRadius = (130f + n * 18f).coerceAtMost(320f)
    for (i in 0 until n) {
        val angle = (2.0 * PI * i) / n
        posX[i] = (cos(angle) * initRadius).toFloat()
        posY[i] = (sin(angle) * initRadius).toFloat()
    }

    val targetDist = 175f
    val repulsionK = 14000f
    val attractionK = 0.045f
    val gravityK = 0.03f

    repeat(90) { step ->
        dispX.fill(0f)
        dispY.fill(0f)

        // Repulsion
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val dx = posX[i] - posX[j]
                val dy = posY[i] - posY[j]
                val distSq = (dx * dx + dy * dy).coerceAtLeast(16f)
                val dist = sqrt(distSq)
                val force = repulsionK / distSq
                val fx = (dx / dist) * force
                val fy = (dy / dist) * force
                dispX[i] += fx
                dispY[i] += fy
                dispX[j] -= fx
                dispY[j] -= fy
            }
        }

        // Edge springs
        for (e in graph.edges) {
            val a = indexById[e.sourceId] ?: continue
            val b = indexById[e.targetId] ?: continue
            val dx = posX[b] - posX[a]
            val dy = posY[b] - posY[a]
            val dist = sqrt((dx * dx + dy * dy).coerceAtLeast(1f))
            val force = (dist - targetDist) * attractionK
            val fx = (dx / dist) * force
            val fy = (dy / dist) * force
            dispX[a] += fx
            dispY[a] += fy
            dispX[b] -= fx
            dispY[b] -= fy
        }

        // Gentle gravity to keep disconnected orphans near the cluster
        for (i in 0 until n) {
            dispX[i] -= posX[i] * gravityK
            dispY[i] -= posY[i] * gravityK
        }

        val cooling = (1f - step / 100f).coerceAtLeast(0.1f) * 28f
        for (i in 0 until n) {
            val len = sqrt(dispX[i] * dispX[i] + dispY[i] * dispY[i]).coerceAtLeast(0.01f)
            val clamped = len.coerceAtMost(cooling)
            posX[i] += (dispX[i] / len) * clamped
            posY[i] += (dispY[i] / len) * clamped
        }
    }

    // Center centroid
    val meanX = posX.average().toFloat()
    val meanY = posY.average().toFloat()
    return ids.mapIndexed { i, id ->
        id to Vec2(posX[i] - meanX, posY[i] - meanY)
    }.toMap()
}
