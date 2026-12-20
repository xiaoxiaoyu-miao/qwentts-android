package com.demo.tts

import com.demo.tts.data.DocumentKind
import com.demo.tts.data.GenerationStage
import com.demo.tts.data.GenerationState
import com.demo.tts.data.InferenceBudget
import com.demo.tts.data.ModelFile
import com.demo.tts.data.ModelType
import com.demo.tts.data.QwenUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenUiStateTest {

    private val baseTalker = ModelFile("base.gguf", "/models/base.gguf", 1024L)
    private val customTalker = ModelFile("custom.gguf", "/models/custom.gguf", 1536L)
    private val codec = ModelFile("codec.gguf", "/models/codec.gguf", 2048L)
    private val reference = ModelFile("ref.wav", "/references/ref.wav", 4096L)

    @Test
    fun customVoice_canGenerateWithModelsOnly() {
        val state = QwenUiState(
            text = "你好，世界",
            modelType = ModelType.CUSTOM_VOICE,
            customTalker = customTalker,
            codec = codec
        )
        assertEquals(customTalker, state.activeTalker)
        assertTrue(state.modelsReady)
        assertTrue(state.cloneReady)
        assertTrue(state.canGenerate)
    }

    @Test
    fun baseModel_requiresReferenceAudioAndTranscript() {
        val withoutReference = QwenUiState(
            text = "克隆这段话",
            modelType = ModelType.BASE,
            baseTalker = baseTalker,
            codec = codec
        )
        assertEquals(baseTalker, withoutReference.activeTalker)
        assertFalse(withoutReference.cloneReady)
        assertFalse(withoutReference.canGenerate)

        val ready = withoutReference.copy(
            referenceAudio = reference,
            referenceText = "参考音频的逐字文本"
        )
        assertTrue(ready.cloneReady)
        assertTrue(ready.canGenerate)
    }

    @Test
    fun bothTalkersCoexist_withoutOverwriting() {
        val state = QwenUiState(
            modelType = ModelType.BASE,
            baseTalker = baseTalker,
            customTalker = customTalker,
            codec = codec
        )
        assertEquals(baseTalker, state.activeTalker)
        val asCustom = state.copy(modelType = ModelType.CUSTOM_VOICE)
        assertEquals(customTalker, asCustom.activeTalker)
        // 切换类型不应丢失另一个 talker
        assertEquals(baseTalker, asCustom.baseTalker)
        assertEquals(customTalker, state.customTalker)
    }

    @Test
    fun activeTalker_nullWhenMissingForSelectedType() {
        val state = QwenUiState(modelType = ModelType.BASE, customTalker = customTalker, codec = codec)
        assertNull(state.activeTalker)
        assertFalse(state.modelsReady)
    }

    @Test
    fun runningGeneration_blocksNewGeneration() {
        val state = QwenUiState(
            text = "你好",
            customTalker = customTalker,
            codec = codec,
            generation = GenerationState(GenerationStage.SYNTHESIZING, "合成中")
        )
        assertTrue(state.generation.isRunning)
        assertFalse(state.canGenerate)
    }

    @Test
    fun emptyText_blocksGeneration() {
        val state = QwenUiState(customTalker = customTalker, codec = codec)
        assertFalse(state.canGenerate)
    }

    @Test
    fun documentKinds_areDistinct() {
        val values = DocumentKind.entries
        assertTrue(
            values.containsAll(
                listOf(
                    DocumentKind.BASE_TALKER,
                    DocumentKind.CUSTOM_TALKER,
                    DocumentKind.CODEC,
                    DocumentKind.REFERENCE_AUDIO
                )
            )
        )
        assertTrue(values.size == 4)
    }

    @Test
    fun baseFrameCap_scalesWithTextAndNeverRunsAway() {
        // 短句也必须被限制在很小的上限内，不能退回 CLI 默认的 2048 帧
        val shortCap = InferenceBudget.baseMaxNew("你好", 512)
        assertTrue(shortCap in 96..512)
        assertTrue(shortCap < 512)

        // 更长的文本允许更多帧，但仍不超过配置上限
        val mediumCap = InferenceBudget.baseMaxNew("这是一段用于测试较长文本上限的句子。".repeat(8), 512)
        assertTrue(mediumCap > shortCap)
        assertEquals(512, mediumCap)

        // 无论文本多长，都不会超过用户配置的上限
        val longCap = InferenceBudget.baseMaxNew("长".repeat(5000), 512)
        assertEquals(512, longCap)

        // 用户调大上限时，Base 也最多到 2048 帧（CLI 默认值），不会无限推理
        val hugeCap = InferenceBudget.baseMaxNew("长".repeat(5000), 4096)
        assertEquals(2048, hugeCap)
    }
}
