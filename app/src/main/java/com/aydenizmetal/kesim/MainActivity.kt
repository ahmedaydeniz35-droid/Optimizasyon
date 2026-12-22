package com.aydenizmetal.kesim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class DragTool { KAYIT, KAPI, KANAT }
enum class KayitSplitMode(val label: String) { HALF("1/2 Ortadan"), THIRD("1/3 Üç Eşit") }
enum class ArrowDir { LEFT, RIGHT }
enum class CellContent { EMPTY, DOOR, SASH }

data class SashOrDoor(
    val type: CellContent,
    val arrowDir: ArrowDir = ArrowDir.LEFT, // Ok sola -> sağa açılır, kol sağda; Ok sağa -> sola açılır, kol solda
    val hasThreshold: Boolean = true
)

data class CellNode(
    val id: String,
    val widthMm: Int,
    val heightMm: Int,
    val isHorizontalSplit: Boolean = false,
    val children: List<CellNode> = emptyList(),
    val content: SashOrDoor? = null
)

data class CutSummary(
    val kasaMeters: Double,
    val kayitMeters: Double,
    val kanatMeters: Double,
    val esikSilinenKapilar: Int
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1F4E78),
                    secondary = Color(0xFF2E7D32),
                    surface = Color(0xFFF5F7FA)
                )
            ) {
                OptimizasyonScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptimizasyonScreen() {
    var totalWidthMm by remember { mutableStateOf(1800) }
    var totalHeightMm by remember { mutableStateOf(2100) }
    var profileSeries by remember { mutableStateOf("Aldoks") }
    var kayitMode by remember { mutableStateOf(KayitSplitMode.HALF) }

    var root by remember {
        mutableStateOf(
            CellNode(
                id = "root",
                widthMm = 1800,
                heightMm = 2100,
                content = null
            )
        )
    }

    var selectedId by remember { mutableStateOf<String?>(null) }
    var activeDragTool by remember { mutableStateOf<DragTool?>(null) }
    var dragFingerPos by remember { mutableStateOf(Offset.Zero) }
    var canvasBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var dropTargetId by remember { mutableStateOf<String?>(null) }

    // Ölçü düzenleme dialogu
    var editingNode by remember { mutableStateOf<CellNode?>(null) }
    var editWidthText by remember { mutableStateOf("") }
    var editHeightText by remember { mutableStateOf("") }

    // Kapı/kanat aksiyon menüsü
    var actionNode by remember { mutableStateOf<CellNode?>(null) }

    fun syncDimensions(newW: Int, newH: Int) {
        totalWidthMm = newW.coerceAtLeast(400)
        totalHeightMm = newH.coerceAtLeast(400)
        root = resizeTree(root, totalWidthMm, totalHeightMm)
    }

    fun applyKayitToNode(targetId: String) {
        root = splitNode(root, targetId, kayitMode)
        selectedId = targetId
    }

    fun applyContentToNode(targetId: String, tool: DragTool) {
        val content = when (tool) {
            DragTool.KAPI -> SashOrDoor(CellContent.DOOR, ArrowDir.LEFT, hasThreshold = true)
            DragTool.KANAT -> SashOrDoor(CellContent.SASH, ArrowDir.RIGHT, hasThreshold = true)
            DragTool.KAYIT -> return
        }
        root = setContentOnLeaf(root, targetId, content)
        selectedId = targetId
    }

    val summary = remember(root, totalWidthMm, totalHeightMm) {
        computeSummary(root, totalWidthMm, totalHeightMm)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Aydeniz Metal • Kesim", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Seri: $profileSeries • ${totalWidthMm}×${totalHeightMm} mm", fontSize = 12.sp)
                    }
                },
                actions = {
                    TextButton(onClick = {
                        profileSeries = if (profileSeries == "Aldoks") "C60" else "Aldoks"
                    }) {
                        Text(profileSeries, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = {
                        root = CellNode("root", totalWidthMm, totalHeightMm)
                        selectedId = null
                    }) {
                        Text("Sıfırla", color = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF1F4E78),
                    titleContentColor = Color.White
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFFF5F7FA))
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Dış ölçü & kayıt modu
                item {
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = totalWidthMm.toString(),
                                    onValueChange = { v -> v.toIntOrNull()?.let { syncDimensions(it, totalHeightMm) } },
                                    label = { Text("Genişlik (mm)") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = totalHeightMm.toString(),
                                    onValueChange = { v -> v.toIntOrNull()?.let { syncDimensions(totalWidthMm, it) } },
                                    label = { Text("Yükseklik (mm)") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Kayıt Modu:", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                KayitSplitMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = kayitMode == mode,
                                        onClick = { kayitMode = mode },
                                        label = { Text(mode.label) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Sürükle-bırak araç paleti
                item {
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Sürükle & Bırak Araçları",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                "Kayıt, Kapı veya Kanadı kasanın içine sürükleyip bırak. Ok sola → sağa açılır (kol sağda); ok sağa → sola açılır (kol solda).",
                                fontSize = 12.sp,
                                color = Color(0xFF455A64)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                DraggableToolChip(
                                    label = "Kayıt",
                                    tool = DragTool.KAYIT,
                                    color = Color(0xFF1F4E78),
                                    modifier = Modifier.weight(1f),
                                    onDragStart = { pos ->
                                        activeDragTool = DragTool.KAYIT
                                        dragFingerPos = pos
                                    },
                                    onDragMove = { pos ->
                                        dragFingerPos = pos
                                        dropTargetId = findLeafAtPoint(root, canvasBounds, pos)
                                    },
                                    onDragEnd = {
                                        val target = dropTargetId ?: selectedId ?: "root"
                                        applyKayitToNode(target)
                                        activeDragTool = null
                                        dropTargetId = null
                                    }
                                )
                                DraggableToolChip(
                                    label = "Kapı",
                                    tool = DragTool.KAPI,
                                    color = Color(0xFF8D4E2A),
                                    modifier = Modifier.weight(1f),
                                    onDragStart = { pos ->
                                        activeDragTool = DragTool.KAPI
                                        dragFingerPos = pos
                                    },
                                    onDragMove = { pos ->
                                        dragFingerPos = pos
                                        dropTargetId = findLeafAtPoint(root, canvasBounds, pos)
                                    },
                                    onDragEnd = {
                                        val target = dropTargetId ?: selectedId
                                        if (target != null) applyContentToNode(target, DragTool.KAPI)
                                        activeDragTool = null
                                        dropTargetId = null
                                    }
                                )
                                DraggableToolChip(
                                    label = "Kanat",
                                    tool = DragTool.KANAT,
                                    color = Color(0xFF2E7D32),
                                    modifier = Modifier.weight(1f),
                                    onDragStart = { pos ->
                                        activeDragTool = DragTool.KANAT
                                        dragFingerPos = pos
                                    },
                                    onDragMove = { pos ->
                                        dragFingerPos = pos
                                        dropTargetId = findLeafAtPoint(root, canvasBounds, pos)
                                    },
                                    onDragEnd = {
                                        val target = dropTargetId ?: selectedId
                                        if (target != null) applyContentToNode(target, DragTool.KANAT)
                                        activeDragTool = null
                                        dropTargetId = null
                                    }
                                )
                            }
                        }
                    }
                }

                // Çizim alanı
                item {
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            val ratio = (totalWidthMm.toFloat() / totalHeightMm.toFloat()).coerceIn(0.45f, 1.8f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .border(4.dp, Color(0xFF263238), RoundedCornerShape(4.dp))
                                    .background(Color(0xFFEAF3FA))
                                    .onGloballyPositioned { coords ->
                                        canvasBounds = coords.boundsInRoot()
                                    }
                            ) {
                                CellTreeView(
                                    node = root,
                                    selectedId = selectedId,
                                    dropTargetId = dropTargetId,
                                    onSelect = { node ->
                                        selectedId = node.id
                                        if (node.children.isEmpty() && node.content != null) {
                                            actionNode = node
                                        }
                                    },
                                    onEditSize = { node ->
                                        editingNode = node
                                        editWidthText = node.widthMm.toString()
                                        editHeightText = node.heightMm.toString()
                                    }
                                )
                            }
                        }
                    }
                }

                // Seçili bölme hızlı kontrolleri
                item {
                    val current = selectedId?.let { findNode(root, it) }
                    if (current != null) {
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Seçili: ${current.widthMm}×${current.heightMm} mm", fontWeight = FontWeight.Bold)
                                    val c = current.content
                                    if (c != null) {
                                        val opens = if (c.arrowDir == ArrowDir.LEFT) "Sağa açılır • Kol sağda" else "Sola açılır • Kol solda"
                                        val esik = if (c.hasThreshold) "Eşikli" else "Eşiksiz"
                                        Text("$opens • $esik", fontSize = 12.sp)
                                    }
                                }
                                IconButton(onClick = {
                                    editingNode = current
                                    editWidthText = current.widthMm.toString()
                                    editHeightText = current.heightMm.toString()
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Ölçü Değiştir")
                                }
                                if (current.content != null) {
                                    IconButton(onClick = { actionNode = current }) {
                                        Icon(Icons.Default.OpenWith, contentDescription = "Kapı/Kanat Ayar")
                                    }
                                }
                                if (current.id != "root") {
                                    IconButton(onClick = {
                                        root = removeNode(root, current.id)
                                        selectedId = null
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Sil")
                                    }
                                }
                            }
                        }
                    }
                }

                // Kesim / metraj özeti
                item {
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Metraj Özeti ($profileSeries)", fontWeight = FontWeight.Bold)
                            Text("Kasa: ${"%.2f".format(summary.kasaMeters)} m")
                            Text("Kayıt: ${"%.2f".format(summary.kayitMeters)} m")
                            Text("Kapı / Kanat: ${"%.2f".format(summary.kanatMeters)} m")
                            Text("Eşiksiz Kapı Sayısı: ${summary.esikSilinenKapilar}")
                        }
                    }
                }
            }

            // Sürükleme sırasında parmak altında gezen hayalet etiket
            if (activeDragTool != null) {
                Surface(
                    modifier = Modifier.offset {
                        IntOffset(
                            (dragFingerPos.x - 45f).roundToInt(),
                            (dragFingerPos.y - 45f).roundToInt()
                        )
                    },
                    color = Color(0xFF1F4E78),
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = when (activeDragTool) {
                            DragTool.KAYIT -> "Kayıt (${kayitMode.label})"
                            DragTool.KAPI -> "Kapı"
                            DragTool.KANAT -> "Kanat"
                            null -> ""
                        },
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Ölçü değiştirme dialogu
    editingNode?.let { target ->
        AlertDialog(
            onDismissRequest = { editingNode = null },
            title = { Text("Bölme Ölçüsü") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editWidthText,
                        onValueChange = { editWidthText = it },
                        label = { Text("Genişlik (mm)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editHeightText,
                        onValueChange = { editHeightText = it },
                        label = { Text("Yükseklik (mm)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val w = editWidthText.toIntOrNull() ?: target.widthMm
                    val h = editHeightText.toIntOrNull() ?: target.heightMm
                    root = updateNodeSize(root, target.id, w.coerceAtLeast(150), h.coerceAtLeast(150))
                    editingNode = null
                }) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { editingNode = null }) { Text("İptal") }
            }
        )
    }

    // Kapı / Kanat dokunma menüsü (Ok yönü & Eşik Sil)
    actionNode?.let { target ->
        val c = target.content ?: return@let
        AlertDialog(
            onDismissRequest = { actionNode = null },
            title = {
                Text(if (c.type == CellContent.DOOR) "Kapı Ayarları" else "Kanat Ayarları")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (c.arrowDir == ArrowDir.LEFT)
                            "Ok sola bakıyor → Sağa açılır, kol sağda."
                        else
                            "Ok sağa bakıyor → Sola açılır, kol solda.",
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            root = setArrowDir(root, target.id, ArrowDir.LEFT)
                            actionNode = findNode(root, target.id)
                        }) {
                            Icon(Icons.Default.ArrowBack, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Ok Sola")
                        }
                        Button(onClick = {
                            root = setArrowDir(root, target.id, ArrowDir.RIGHT)
                            actionNode = findNode(root, target.id)
                        }) {
                            Text("Ok Sağa")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.ArrowForward, null)
                        }
                    }
                    if (c.type == CellContent.DOOR) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                root = setThreshold(root, target.id, false)
                                actionNode = findNode(root, target.id)
                            }) {
                                Text("Eşik Sil")
                            }
                            if (!c.hasThreshold) {
                                TextButton(onClick = {
                                    root = setThreshold(root, target.id, true)
                                    actionNode = findNode(root, target.id)
                                }) {
                                    Text("Eşik Geri Getir")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionNode = null }) { Text("Tamam") }
            }
        )
    }
}

@Composable
private fun DraggableToolChip(
    label: String,
    tool: DragTool,
    color: Color,
    modifier: Modifier = Modifier,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    var chipOrigin by remember { mutableStateOf(Offset.Zero) }
    var currentOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .onGloballyPositioned { chipOrigin = it.boundsInRoot().topLeft }
            .pointerInput(tool) {
                detectDragGestures(
                    onDragStart = { local ->
                        currentOffset = local
                        onDragStart(chipOrigin + local)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOffset += dragAmount
                        onDragMove(chipOrigin + currentOffset)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CellTreeView(
    node: CellNode,
    selectedId: String?,
    dropTargetId: String?,
    onSelect: (CellNode) -> Unit,
    onEditSize: (CellNode) -> Unit
) {
    val isSelected = node.id == selectedId
    val isDropTarget = node.id == dropTargetId && node.children.isEmpty()

    if (node.children.isNotEmpty()) {
        val totalWeight = node.children.sumOf { it.widthMm.coerceAtLeast(1) }.toFloat()
        Row(modifier = Modifier.fillMaxSize()) {
            node.children.forEachIndexed { index, child ->
                val w = (child.widthMm.coerceAtLeast(1) / totalWeight).coerceAtLeast(0.05f)
                Box(modifier = Modifier.weight(w).fillMaxHeight()) {
                    CellTreeView(child, selectedId, dropTargetId, onSelect, onEditSize)
                }
                if (index < node.children.lastIndex) {
                    // Kayıt profili çizgisi
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .fillMaxHeight()
                            .background(Color(0xFF1F4E78))
                    )
                }
            }
        }
    } else {
        val content = node.content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = if (isDropTarget || isSelected) 3.dp else 1.dp,
                    color = when {
                        isDropTarget -> Color(0xFFFF9800)
                        isSelected -> Color(0xFF1F4E78)
                        else -> Color(0xFF78909C)
                    }
                )
                .pointerInput(node.id) {
                    detectTapGestures(
                        onTap = { onSelect(node) },
                        onLongPress = { onEditSize(node) }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (content != null) {
                    drawLeafContent(content)
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable { onEditSize(node) }
            ) {
                Text("${node.widthMm} mm", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1A237E))
            }
        }
    }
}

private fun DrawScope.drawLeafContent(content: SashOrDoor) {
    val pad = 8.dp.toPx()
    val w = size.width - pad * 2
    val h = size.height - pad * 2
    if (w <= 0f || h <= 0f) return

    val strokeColor = if (content.type == CellContent.DOOR) Color(0xFF8D4E2A) else Color(0xFF2E7D32)
    drawRect(
        color = strokeColor,
        topLeft = Offset(pad, pad),
        size = Size(w, h),
        style = Stroke(width = 3.dp.toPx())
    )

    // Ok sola bakıyorsa -> sağa açılır (kol sağda)
    // Ok sağa bakıyorsa -> sola açılır (kol solda)
    val opensRight = content.arrowDir == ArrowDir.LEFT
    val hingeX = if (opensRight) pad else pad + w
    val handleX = if (opensRight) pad + w - 14.dp.toPx() else pad + 14.dp.toPx()
    val midY = pad + h * 0.55f

    // Açılım üçgeni (kesikli)
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
    val hingePath = Path().apply {
        moveTo(hingeX, pad)
        lineTo(if (opensRight) pad + w else pad, midY)
        lineTo(hingeX, pad + h)
    }
    drawPath(hingePath, color = strokeColor.copy(alpha = 0.7f), style = Stroke(width = 2.dp.toPx(), pathEffect = dash))

    // Ok yönü çizimi
    val arrowStartX = if (content.arrowDir == ArrowDir.LEFT) pad + w * 0.75f else pad + w * 0.25f
    val arrowEndX = if (content.arrowDir == ArrowDir.LEFT) pad + w * 0.25f else pad + w * 0.75f
    val arrowY = pad + h * 0.5f
    drawLine(strokeColor, Offset(arrowStartX, arrowY), Offset(arrowEndX, arrowY), strokeWidth = 4.dp.toPx())
    val headDir = if (content.arrowDir == ArrowDir.LEFT) 1f else -1f
    drawLine(strokeColor, Offset(arrowEndX, arrowY), Offset(arrowEndX + headDir * 16f, arrowY - 12f), strokeWidth = 4.dp.toPx())
    drawLine(strokeColor, Offset(arrowEndX, arrowY), Offset(arrowEndX + headDir * 16f, arrowY + 12f), strokeWidth = 4.dp.toPx())

    // Kol
    drawCircle(
        color = Color(0xFF111111),
        radius = 7.dp.toPx(),
        center = Offset(handleX, midY)
    )

    // Eşiksiz kapı: alt kasada eşik silinmişse kırmızı çarpı/kesik çizgi göster
    if (content.type == CellContent.DOOR && !content.hasThreshold) {
        drawLine(
            color = Color(0xFFD32F2F),
            start = Offset(pad, pad + h + pad * 0.5f),
            end = Offset(pad + w, pad + h + pad * 0.5f),
            strokeWidth = 5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        )
    }
}

private fun splitNode(node: CellNode, targetId: String, mode: KayitSplitMode): CellNode {
    if (node.id == targetId) {
        val parts = if (mode == KayitSplitMode.HALF) 2 else 3
        val baseW = (node.widthMm / parts).coerceAtLeast(150)
        val remainder = node.widthMm - baseW * (parts - 1)
        val children = (0 until parts).map { idx ->
            val w = if (idx == parts - 1) remainder else baseW
            CellNode(
                id = "${node.id}_k${System.nanoTime()}_$idx",
                widthMm = w,
                heightMm = node.heightMm,
                content = node.content?.takeIf { parts == 2 && idx == 0 }
            )
        }
        return node.copy(children = children, content = null)
    }
    if (node.children.isEmpty()) return node
    return node.copy(children = node.children.map { splitNode(it, targetId, mode) })
}

private fun setContentOnLeaf(node: CellNode, targetId: String, content: SashOrDoor): CellNode {
    if (node.id == targetId && node.children.isEmpty()) {
        return node.copy(content = content)
    }
    if (node.children.isEmpty()) return node
    return node.copy(children = node.children.map { setContentOnLeaf(it, targetId, content) })
}

private fun setArrowDir(node: CellNode, targetId: String, dir: ArrowDir): CellNode {
    if (node.id == targetId && node.content != null) {
        return node.copy(content = node.content.copy(arrowDir = dir))
    }
    return node.copy(children = node.children.map { setArrowDir(it, targetId, dir) })
}

private fun setThreshold(node: CellNode, targetId: String, hasThreshold: Boolean): CellNode {
    if (node.id == targetId && node.content != null) {
        return node.copy(content = node.content.copy(hasThreshold = hasThreshold))
    }
    return node.copy(children = node.children.map { setThreshold(it, targetId, hasThreshold) })
}

private fun updateNodeSize(node: CellNode, targetId: String, newW: Int, newH: Int): CellNode {
    if (node.id == targetId) return node.copy(widthMm = newW, heightMm = newH)
    if (node.children.isEmpty()) return node
    val updatedChildren = node.children.map { updateNodeSize(it, targetId, newW, newH) }
    val sumW = updatedChildren.sumOf { it.widthMm }
    return node.copy(widthMm = sumW, children = updatedChildren)
}

private fun resizeTree(node: CellNode, newW: Int, newH: Int): CellNode {
    if (node.children.isEmpty()) return node.copy(widthMm = newW, heightMm = newH)
    val oldSum = node.children.sumOf { it.widthMm }.coerceAtLeast(1)
    val scaled = node.children.mapIndexed { i, child ->
        val cw = if (i == node.children.lastIndex) {
            (newW - node.children.dropLast(1).sumOf { (it.widthMm * newW) / oldSum }).coerceAtLeast(150)
        } else {
            ((child.widthMm * newW) / oldSum).coerceAtLeast(150)
        }
        resizeTree(child, cw, newH)
    }
    return node.copy(widthMm = newW, heightMm = newH, children = scaled)
}

private fun removeNode(node: CellNode, targetId: String): CellNode {
    if (node.children.isEmpty()) return node
    val filtered = node.children.filterNot { it.id == targetId }
    if (filtered.size == 1 && filtered.first().children.isEmpty()) {
        return filtered.first().copy(id = node.id, widthMm = node.widthMm, heightMm = node.heightMm)
    }
    return node.copy(children = filtered.map { removeNode(it, targetId) })
}

private fun findNode(node: CellNode, targetId: String): CellNode? {
    if (node.id == targetId) return node
    for (c in node.children) {
        val found = findNode(c, targetId)
        if (found != null) return found
    }
    return null
}

private fun findLeafAtPoint(node: CellNode, bounds: androidx.compose.ui.geometry.Rect, point: Offset): String? {
    if (!bounds.contains(point)) return null
    val relX = ((point.x - bounds.left) / bounds.width.coerceAtLeast(1f)).coerceIn(0f, 0.999f)
    fun walk(current: CellNode, x0: Float, x1: Float): String? {
        if (current.children.isEmpty()) return current.id
        val totalW = current.children.sumOf { it.widthMm }.toFloat().coerceAtLeast(1f)
        var cursor = x0
        for (child in current.children) {
            val span = (x1 - x0) * (child.widthMm / totalW)
            val next = cursor + span
            if (relX in cursor..next) {
                return walk(child, cursor, next)
            }
            cursor = next
        }
        return current.children.last().id
    }
    return walk(node, 0f, 1f)
}

private fun computeSummary(node: CellNode, totalW: Int, totalH: Int): CutSummary {
    var kayitCount = 0
    var kayitHeightSum = 0
    var kanatMeters = 0.0
    var esikSilinen = 0

    fun walk(n: CellNode) {
        if (n.children.isNotEmpty()) {
            kayitCount += (n.children.size - 1)
            kayitHeightSum += n.heightMm * (n.children.size - 1)
            n.children.forEach { walk(it) }
        } else {
            val c = n.content
            if (c != null) {
                kanatMeters += (n.widthMm * 2 + n.heightMm * 2) / 1000.0
                if (c.type == CellContent.DOOR && !c.hasThreshold) {
                    esikSilinen += 1
                }
            }
        }
    }
    walk(node)

    val kasaMeters = (totalW * 2 + totalH * 2) / 1000.0 - (esikSilinen * (totalW / 1000.0))
    return CutSummary(
        kasaMeters = kasaMeters.coerceAtLeast(0.0),
        kayitMeters = kayitHeightSum / 1000.0,
        kanatMeters = kanatMeters,
        esikSilinenKapilar = esikSilinen
    )
}
