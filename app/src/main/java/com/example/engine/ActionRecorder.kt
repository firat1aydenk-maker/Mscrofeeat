package com.example.engine

import com.example.domain.BlockType
import com.example.domain.MacroBlock
import java.util.UUID

data class RecordedAction(
    val x: Int,
    val y: Int,
    val waitBeforeMs: Long
)

class ActionRecorder {
    private val steps = mutableListOf<RecordedAction>()
    private var lastEventTimeMs: Long = 0L

    @Synchronized
    fun start() {
        steps.clear()
        lastEventTimeMs = System.currentTimeMillis()
    }

    @Synchronized
    fun recordTap(x: Int, y: Int): Int {
        val now = System.currentTimeMillis()
        val delta = if (steps.isEmpty()) 0L else (now - lastEventTimeMs).coerceIn(50L, 15_000L)
        lastEventTimeMs = now
        steps.add(RecordedAction(x, y, delta))
        return steps.size
    }

    @Synchronized
    fun stopAndBuildBlocks(): List<MacroBlock> {
        val snapshot = steps.toList()
        steps.clear()
        val blocks = mutableListOf<MacroBlock>()
        snapshot.forEachIndexed { idx, act ->
            if (act.waitBeforeMs > 0L) {
                blocks.add(
                    MacroBlock(
                        id = "rec_w_${UUID.randomUUID().toString().take(5)}",
                        type = BlockType.ASYNC_WAIT,
                        title = "Kayıtlı Bekleme",
                        param1 = act.waitBeforeMs.toString()
                    )
                )
            }
            blocks.add(
                MacroBlock(
                    id = "rec_t_${idx}_${UUID.randomUUID().toString().take(4)}",
                    type = BlockType.TOUCH_TAP,
                    title = "Kayıtlı Tıklama #${idx + 1}",
                    param1 = act.x.toString(),
                    param2 = act.y.toString()
                )
            )
        }
        return blocks
    }
}
