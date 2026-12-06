package com.archnote.core.math

import com.archnote.core.common.IoDispatcher
import com.archnote.core.domain.MathModelManager
import com.archnote.core.model.MathAngleMode
import com.archnote.core.model.MathModelStatus
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TimedInkPoint(
    val x: Float,
    val y: Float,
    val timestampMs: Long,
)

data class TimedInkStroke(
    val points: List<TimedInkPoint>,
)

sealed interface MathRecognitionOutcome {
    data class Success(val result: MathEvalResult) : MathRecognitionOutcome
    data object ModelNotDownloaded : MathRecognitionOutcome
    data object NoValidExpression : MathRecognitionOutcome
    data class Error(val message: String) : MathRecognitionOutcome
}

/**
 * 100% offline handwritten math recognition & evaluation engine:
 * - ML Kit Digital Ink Recognition (`en-US`) running completely on-device after one-time Wi-Fi download.
 * - mXparser 6.1.0 local evaluation in DEG (default) or RAD mode.
 */
@Singleton
class OfflineMathEngine @Inject constructor(
    private val evaluator: OfflineMathEvaluator,
    val variableRegistry: PageVariableRegistry,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : MathModelManager {

    private val modelIdentifier: DigitalInkRecognitionModelIdentifier =
        DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US")
            ?: error("ML Kit en-US Digital Ink model identifier unavailable")

    private val model: DigitalInkRecognitionModel =
        DigitalInkRecognitionModel.builder(modelIdentifier).build()

    private val remoteModelManager: RemoteModelManager by lazy {
        RemoteModelManager.getInstance()
    }

    private val recognizer: DigitalInkRecognizer by lazy {
        DigitalInkRecognition.getClient(
            DigitalInkRecognizerOptions.builder(model).build(),
        )
    }

    private val downloadMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val scannedAssignmentKeysByPage = HashMap<String, MutableSet<String>>()

    private val _modelStatus = MutableStateFlow<MathModelStatus>(MathModelStatus.NotDownloaded)
    override val modelStatus: StateFlow<MathModelStatus> = _modelStatus.asStateFlow()

    init {
        scope.launch {
            refreshModelStatus()
        }
    }

    override suspend fun refreshModelStatus() {
        if (_modelStatus.value == MathModelStatus.Downloading) return
        val downloaded = withContext(ioDispatcher) {
            runCatching { remoteModelManager.isModelDownloaded(model).awaitTask() }.getOrDefault(false)
        }
        if (_modelStatus.value != MathModelStatus.Downloading) {
            _modelStatus.value = if (downloaded) {
                MathModelStatus.Ready
            } else {
                MathModelStatus.NotDownloaded
            }
        }
    }

    override suspend fun downloadModel() {
        downloadMutex.withLock {
            val alreadyDownloaded = withContext(ioDispatcher) {
                runCatching { remoteModelManager.isModelDownloaded(model).awaitTask() }.getOrDefault(false)
            }
            if (alreadyDownloaded) {
                _modelStatus.value = MathModelStatus.Ready
                return
            }

            _modelStatus.value = MathModelStatus.Downloading
            val result = withContext(ioDispatcher) {
                runCatching {
                    val conditions = DownloadConditions.Builder().build()
                    remoteModelManager.download(model, conditions).awaitTask()
                }
            }
            _modelStatus.value = if (result.isSuccess) {
                MathModelStatus.Ready
            } else {
                MathModelStatus.Error("Download failed — check Wi-Fi and try again")
            }
        }
    }

    fun registerPageVariable(pageId: String, name: String, value: Double): Boolean =
        variableRegistry.register(pageId, name, value)

    fun registerVariablesFromText(pageId: String, text: String) {
        val extracted = variableRegistry.extractVariablesFromText(text)
        if (extracted.isNotEmpty()) {
            variableRegistry.registerAll(pageId, extracted)
        }
    }

    fun getPageVariables(pageId: String): Map<String, Double> =
        variableRegistry.getAll(pageId)

    fun clearPageVariables(pageId: String) {
        variableRegistry.clearPage(pageId)
        synchronized(scannedAssignmentKeysByPage) {
            scannedAssignmentKeysByPage.remove(pageId)
        }
    }

    suspend fun recognizeAndEvaluate(
        strokes: List<TimedInkStroke>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
    ): MathRecognitionOutcome {
        if (strokes.isEmpty()) return MathRecognitionOutcome.NoValidExpression

        if (_modelStatus.value != MathModelStatus.Ready) {
            refreshModelStatus()
            if (_modelStatus.value != MathModelStatus.Ready) {
                return MathRecognitionOutcome.ModelNotDownloaded
            }
        }

        val inkAndContext = buildInkAndContext(strokes) ?: return MathRecognitionOutcome.NoValidExpression
        val (ink, recognitionContext) = inkAndContext

        val recognitionResult = runCatching {
            recognizer.recognize(ink, recognitionContext).awaitTask()
        }.getOrElse {
            return MathRecognitionOutcome.Error("Recognition failed")
        }

        val candidates = recognitionResult.candidates.map { it.text }
        val evaluated = evaluator.evaluateCandidates(
            candidates = candidates,
            angleMode = angleMode,
            requireOperator = requireOperator,
        ) ?: return MathRecognitionOutcome.NoValidExpression

        return MathRecognitionOutcome.Success(evaluated)
    }

    suspend fun recognizeAndEvaluateForPage(
        pageId: String,
        strokes: List<TimedInkStroke>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
        assignmentLinesAbove: List<Pair<String, List<TimedInkStroke>>> = emptyList(),
    ): MathRecognitionOutcome {
        if (strokes.isEmpty()) return MathRecognitionOutcome.NoValidExpression

        if (_modelStatus.value != MathModelStatus.Ready) {
            refreshModelStatus()
            if (_modelStatus.value != MathModelStatus.Ready) {
                return MathRecognitionOutcome.ModelNotDownloaded
            }
        }

        for ((lineKey, lineStrokes) in assignmentLinesAbove) {
            val alreadyScanned = synchronized(scannedAssignmentKeysByPage) {
                lineKey in (scannedAssignmentKeysByPage[pageId] ?: emptySet())
            }
            if (alreadyScanned || lineStrokes.isEmpty()) continue
            val lineInk = buildInkAndContext(lineStrokes) ?: continue
            val lineRecog = runCatching {
                recognizer.recognize(lineInk.first, lineInk.second).awaitTask()
            }.getOrNull()
            if (lineRecog != null) {
                evaluator.evaluateCandidatesForPage(
                    pageId = pageId,
                    candidates = lineRecog.candidates.map { it.text },
                    registry = variableRegistry,
                    angleMode = angleMode,
                    requireOperator = false,
                    autoRegisterAssignment = true,
                )
            }
            synchronized(scannedAssignmentKeysByPage) {
                scannedAssignmentKeysByPage.getOrPut(pageId) { HashSet() }.add(lineKey)
            }
        }

        val inkAndContext = buildInkAndContext(strokes) ?: return MathRecognitionOutcome.NoValidExpression
        val (ink, recognitionContext) = inkAndContext

        val recognitionResult = runCatching {
            recognizer.recognize(ink, recognitionContext).awaitTask()
        }.getOrElse {
            return MathRecognitionOutcome.Error("Recognition failed")
        }

        val candidates = recognitionResult.candidates.map { it.text }
        val evaluated = evaluator.evaluateCandidatesForPage(
            pageId = pageId,
            candidates = candidates,
            registry = variableRegistry,
            angleMode = angleMode,
            requireOperator = requireOperator,
            autoRegisterAssignment = true,
        ) ?: return MathRecognitionOutcome.NoValidExpression

        return MathRecognitionOutcome.Success(evaluated)
    }

    private fun buildInkAndContext(strokes: List<TimedInkStroke>): Pair<Ink, RecognitionContext>? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var pointCount = 0

        for (stroke in strokes) {
            for (pt in stroke.points) {
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
                pointCount++
            }
        }
        if (pointCount == 0) return null

        val inkBuilder = Ink.builder()
        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val strokeBuilder = Ink.Stroke.builder()
            for (pt in stroke.points) {
                strokeBuilder.addPoint(
                    Ink.Point.create(
                        pt.x - minX,
                        pt.y - minY,
                        pt.timestampMs,
                    ),
                )
            }
            inkBuilder.addStroke(strokeBuilder.build())
        }

        val width = (maxX - minX).coerceAtLeast(10f)
        val height = (maxY - minY).coerceAtLeast(10f)
        val context = RecognitionContext.builder()
            .setWritingArea(WritingArea(width, height))
            .build()
        return inkBuilder.build() to context
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { res ->
        if (cont.isActive) cont.resume(res)
    }
    addOnFailureListener { ex ->
        if (cont.isActive) cont.resumeWithException(ex)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MathBindingsModule {
    @Binds
    @Singleton
    abstract fun bindMathModelManager(impl: OfflineMathEngine): MathModelManager
}
