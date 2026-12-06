package com.archnote.core.math

import android.util.Log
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
import kotlinx.coroutines.CancellationException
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

    private val modelIdentifier: DigitalInkRecognitionModelIdentifier by lazy {
        DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US")
            ?: error("ML Kit en-US Digital Ink model identifier unavailable")
    }

    private val model: DigitalInkRecognitionModel by lazy {
        DigitalInkRecognitionModel.builder(modelIdentifier).build()
    }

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

    /**
     * Lightweight, 100% offline handwriting recognition for background search indexing.
     * Never triggers network downloads — only runs when the on-device ML Kit Digital Ink model
     * is already downloaded, returning top text candidates off the main thread.
     */
    suspend fun recognizeHandwritingForSearch(strokes: List<TimedInkStroke>): List<String> {
        if (strokes.isEmpty()) return emptyList()
        return try {
            if (_modelStatus.value != MathModelStatus.Ready) {
                refreshModelStatus()
                if (_modelStatus.value != MathModelStatus.Ready) {
                    return emptyList()
                }
            }
            withContext(ioDispatcher) {
                recognizeClusterWithMlKit(strokes)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(3)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun recognizeAndEvaluate(
        strokes: List<TimedInkStroke>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
    ): MathRecognitionOutcome {
        if (strokes.isEmpty()) return MathRecognitionOutcome.NoValidExpression

        return try {
            if (_modelStatus.value != MathModelStatus.Ready) {
                refreshModelStatus()
                if (_modelStatus.value != MathModelStatus.Ready) {
                    return MathRecognitionOutcome.ModelNotDownloaded
                }
            }

            withContext(ioDispatcher) {
                val has2D = Math2DLayoutParser.has2DStructure(strokes)
                if (has2D) {
                    val spatialCandidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
                        recognizeClusterWithMlKit(cluster)
                    }
                    if (spatialCandidates.isNotEmpty()) {
                        val spatialOutcome = evaluateRecognizedCandidates(
                            candidates = spatialCandidates,
                            angleMode = angleMode,
                            requireOperator = requireOperator,
                        )
                        if (spatialOutcome is MathRecognitionOutcome.Success) {
                            return@withContext spatialOutcome
                        }
                    }
                }

                val candidates = recognizeClusterWithMlKit(strokes)
                if (candidates.isEmpty()) return@withContext MathRecognitionOutcome.NoValidExpression
                evaluateRecognizedCandidates(
                    candidates = candidates,
                    angleMode = angleMode,
                    requireOperator = requireOperator,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            safeLogError("recognizeAndEvaluate failed", t)
            MathRecognitionOutcome.Error("Recognition failed")
        }
    }

    suspend fun recognizeAndEvaluateForPage(
        pageId: String,
        strokes: List<TimedInkStroke>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
        assignmentLinesAbove: List<Pair<String, List<TimedInkStroke>>> = emptyList(),
    ): MathRecognitionOutcome {
        if (strokes.isEmpty()) return MathRecognitionOutcome.NoValidExpression

        return try {
            if (_modelStatus.value != MathModelStatus.Ready) {
                refreshModelStatus()
                if (_modelStatus.value != MathModelStatus.Ready) {
                    return MathRecognitionOutcome.ModelNotDownloaded
                }
            }

            withContext(ioDispatcher) {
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
                        runCatching {
                            evaluator.evaluateCandidatesForPage(
                                pageId = pageId,
                                candidates = lineRecog.candidates.map { it.text },
                                registry = variableRegistry,
                                angleMode = angleMode,
                                requireOperator = false,
                                autoRegisterAssignment = true,
                            )
                        }
                    }
                    synchronized(scannedAssignmentKeysByPage) {
                        scannedAssignmentKeysByPage.getOrPut(pageId) { HashSet() }.add(lineKey)
                    }
                }

                val has2D = Math2DLayoutParser.has2DStructure(strokes)
                if (has2D) {
                    val spatialCandidates = Math2DLayoutParser.parseToExpressionCandidates(strokes) { cluster ->
                        recognizeClusterWithMlKit(cluster)
                    }
                    if (spatialCandidates.isNotEmpty()) {
                        val spatialOutcome = evaluateRecognizedCandidatesForPage(
                            pageId = pageId,
                            candidates = spatialCandidates,
                            angleMode = angleMode,
                            requireOperator = requireOperator,
                        )
                        if (spatialOutcome is MathRecognitionOutcome.Success) {
                            return@withContext spatialOutcome
                        }
                    }
                }

                val candidates = recognizeClusterWithMlKit(strokes)
                if (candidates.isEmpty()) return@withContext MathRecognitionOutcome.NoValidExpression
                evaluateRecognizedCandidatesForPage(
                    pageId = pageId,
                    candidates = candidates,
                    angleMode = angleMode,
                    requireOperator = requireOperator,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            safeLogError("recognizeAndEvaluateForPage failed", t)
            MathRecognitionOutcome.Error("Recognition failed")
        }
    }

    internal fun evaluateRecognizedCandidates(
        candidates: List<String>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
    ): MathRecognitionOutcome = try {
        val evaluated = evaluator.evaluateCandidates(
            candidates = candidates,
            angleMode = angleMode,
            requireOperator = requireOperator,
        )
        if (evaluated != null) {
            MathRecognitionOutcome.Success(evaluated)
        } else {
            MathRecognitionOutcome.NoValidExpression
        }
    } catch (t: Throwable) {
        safeLogError("evaluateRecognizedCandidates failed", t)
        MathRecognitionOutcome.Error("Evaluation failed")
    }

    internal fun evaluateRecognizedCandidatesForPage(
        pageId: String,
        candidates: List<String>,
        angleMode: MathAngleMode,
        requireOperator: Boolean,
    ): MathRecognitionOutcome = try {
        val evaluated = evaluator.evaluateCandidatesForPage(
            pageId = pageId,
            candidates = candidates,
            registry = variableRegistry,
            angleMode = angleMode,
            requireOperator = requireOperator,
            autoRegisterAssignment = true,
        )
        if (evaluated != null) {
            MathRecognitionOutcome.Success(evaluated)
        } else {
            MathRecognitionOutcome.NoValidExpression
        }
    } catch (t: Throwable) {
        safeLogError("evaluateRecognizedCandidatesForPage failed", t)
        MathRecognitionOutcome.Error("Evaluation failed")
    }

    private suspend fun recognizeClusterWithMlKit(cluster: List<TimedInkStroke>): List<String> {
        val inkAndContext = buildInkAndContext(cluster) ?: return emptyList()
        val (ink, recognitionContext) = inkAndContext
        val recognitionResult = recognizer.recognize(ink, recognitionContext).awaitTask()
        return recognitionResult.candidates.map { it.text }
    }

    internal fun buildInkAndContext(strokes: List<TimedInkStroke>): Pair<Ink, RecognitionContext>? {
        return try {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var pointCount = 0

            for (stroke in strokes) {
                for (pt in stroke.points) {
                    if (!pt.x.isFinite() || !pt.y.isFinite()) continue
                    if (pt.x < minX) minX = pt.x
                    if (pt.y < minY) minY = pt.y
                    if (pt.x > maxX) maxX = pt.x
                    if (pt.y > maxY) maxY = pt.y
                    pointCount++
                }
            }
            if (pointCount == 0 || !minX.isFinite() || !minY.isFinite()) return null

            val inkBuilder = Ink.builder()
            var addedStrokes = 0
            var lastTimestampMs = 0L
            for (stroke in strokes) {
                if (stroke.points.isEmpty()) continue
                val strokeBuilder = Ink.Stroke.builder()
                var addedPoints = 0
                for (pt in stroke.points) {
                    if (!pt.x.isFinite() || !pt.y.isFinite()) continue
                    val ts = maxOf(pt.timestampMs, lastTimestampMs)
                    lastTimestampMs = ts
                    strokeBuilder.addPoint(
                        Ink.Point.create(
                            pt.x - minX,
                            pt.y - minY,
                            ts,
                        ),
                    )
                    addedPoints++
                }
                if (addedPoints > 0) {
                    inkBuilder.addStroke(strokeBuilder.build())
                    addedStrokes++
                }
            }
            if (addedStrokes == 0) return null

            val width = (maxX - minX).takeIf { it.isFinite() }?.coerceAtLeast(10f) ?: 10f
            val height = (maxY - minY).takeIf { it.isFinite() }?.coerceAtLeast(10f) ?: 10f
            // ML Kit DigitalInkRecognition 19.0.0 requires preContext to be set explicitly.
            val context = RecognitionContext.builder()
                .setPreContext("")
                .setWritingArea(WritingArea(width, height))
                .build()
            inkBuilder.build() to context
        } catch (t: Throwable) {
            safeLogError("buildInkAndContext failed", t)
            null
        }
    }

    private fun safeLogError(message: String, t: Throwable) {
        runCatching { Log.e(TAG, message, t) }
    }

    companion object {
        private const val TAG = "OfflineMathEngine"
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
