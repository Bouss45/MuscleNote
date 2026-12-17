package com.musclenote.android.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musclenote.android.R
import com.musclenote.android.data.catalog.exerciseDefinitions
import com.musclenote.android.data.model.RestTimerState
import com.musclenote.android.data.model.SetKind
import com.musclenote.android.data.model.Workout
import com.musclenote.android.data.model.WorkoutSet
import com.musclenote.android.data.util.TimeSource
import com.musclenote.android.data.util.parseInstantOrNull
import com.musclenote.android.data.workout.SessionInsights
import com.musclenote.android.data.workout.SetEntryField
import com.musclenote.android.data.workout.SetEntryRules
import com.musclenote.android.data.workout.SetNumber
import com.musclenote.android.data.workout.SetNumbering
import com.musclenote.android.data.workout.SetTimerRules
import com.musclenote.android.data.workout.SupersetRules
import com.musclenote.android.data.workout.WorkoutNotificationRules
import com.musclenote.android.data.workout.WorkoutRules
import com.musclenote.android.data.workout.WorkoutStats
import com.musclenote.android.ui.LocalAppContainer
import com.musclenote.android.ui.components.appLocale
import com.musclenote.android.ui.components.exerciseName
import com.musclenote.android.ui.components.formatNumber
import com.musclenote.android.ui.components.rememberDateFormats
import com.musclenote.android.ui.components.rememberHaptics
import com.musclenote.android.ui.components.workoutDisplayName
import com.musclenote.android.ui.designsystem.components.BottomActionBar
import com.musclenote.android.ui.designsystem.components.ButtonVariant
import com.musclenote.android.ui.designsystem.components.EmptyState
import com.musclenote.android.ui.designsystem.components.LiveHeader
import com.musclenote.android.ui.designsystem.components.RestBanner
import com.musclenote.android.ui.designsystem.components.SetProgress
import com.musclenote.android.ui.designsystem.components.StudioBottomSheet
import com.musclenote.android.ui.designsystem.components.StudioButton
import com.musclenote.android.ui.designsystem.templates.LiveTemplate
import com.musclenote.android.ui.designsystem.theme.Studio
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Séance en cours (SPEC § 15.7, 🔄 D32) au gabarit « en direct » : en-tête fixe (réduire, nom,
 * séries, chrono) et progression ; échauffement ; un bloc par exercice (colonne « Préc. »,
 * suggestion de charge, lignes de série, repos, « + Série »), réordonnable par appui long ; en bas,
 * le pavé numérique pendant une saisie, sinon « Terminer la séance ». « Ajouter un exercice » ouvre
 * le sélecteur en bottom sheet (§ 15.11.2).
 *
 * [onBack] revient à l'Accueil (la séance reste en cours). [onFinished] reçoit l'id de la séance
 * terminée (son résumé s'ouvre, § 15.12), ou `null` après un abandon (retour à l'Accueil).
 * [onOpenHistory] ouvre l'historique d'un exercice (§ 2.8).
 * [initialEntry] ouvre le pavé sur un champ dès l'affichage (aperçus).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    onBack: () -> Unit,
    onOpenHistory: (exerciseId: String) -> Unit,
    onFinished: (finishedWorkoutId: String?) -> Unit,
    initialEntry: EntryTarget? = null,
) {
    val container = LocalAppContainer.current
    val repository = container.workouts
    val current by repository.currentWorkout.collectAsStateWithLifecycle()
    val history by repository.workouts.collectAsStateWithLifecycle()
    val restTimer by container.restTimer.state.collectAsStateWithLifecycle()
    val setTimerState by container.setTimer.state.collectAsStateWithLifecycle()
    val customExercises by repository.customExercises.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val locale = appLocale()
    val dates = rememberDateFormats(container.time.zone())

    val workout = current
    if (workout == null) {
        NoActiveWorkout(onBack)
        return
    }

    val definitions = remember(customExercises) { exerciseDefinitions(customExercises).associateBy { it.id } }
    // § 10.5 : un exercice dont la définition est introuvable est masqué (mais conservé).
    val visible = workout.exercises.filter { it.exerciseId in definitions }
    val visibleIds = visible.map { it.exerciseId }
    val references = remember(history, visibleIds) { visibleIds.associateWith { SessionInsights.reference(history, it) } }
    val restAnchor = SessionInsights.restAnchor(workout) { it in definitions }
    val restRunning = rememberRestRunning(restTimer, container.time)
    // Chrono d'une série au temps (§ 15.18.4) : seulement sur une série non validée de la séance.
    val holdTimer = SetTimerRules.activeOn(setTimerState, workout)
    val holdSeconds = rememberHoldSeconds(holdTimer, container.time)

    // Saisie au pavé (§ 15.7.4) ; fermée si sa série disparaît (supprimée, exercice retiré).
    val entry = rememberSaveable(saver = SetEntryState.Saver) {
        SetEntryState().also { state ->
            val set = initialEntry?.let { t -> visible.firstOrNull { it.exerciseId == t.exerciseId }?.sets?.firstOrNull { it.id == t.setId } }
            if (initialEntry != null && set != null) state.open(initialEntry, SetEntryRules.entryText(initialEntry.field.read(set), initialEntry.field, locale))
        }
    }
    val target = entry.target
    val targetExercise = target?.let { t -> visible.firstOrNull { it.exerciseId == t.exerciseId } }
    val targetSet = targetExercise?.sets?.firstOrNull { it.id == target.setId }
    LaunchedEffect(target, targetSet == null) { if (target != null && targetSet == null) entry.close() }
    BackHandler(enabled = targetSet != null) { entry.close() }

    // Bottom sheets.
    var warmupOpen by rememberSaveable { mutableStateOf(false) }
    var warmupDone by rememberSaveable { mutableIntStateOf(0) }
    var optionsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var removeFor by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteSetOf by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteSetId by rememberSaveable { mutableStateOf<String?>(null) }
    var finishOpen by rememberSaveable { mutableStateOf(false) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val onAddExercise = { pickerOpen = true }

    // Pendant un glisser-déposer, l'ordre vit ici ; il part au dépôt au relâchement (§ 2.4).
    var dragOrder by remember { mutableStateOf<List<String>?>(null) }
    val byId = visible.associateBy { it.exerciseId }
    val ordered = (dragOrder ?: visibleIds).mapNotNull { byId[it] }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val order = dragOrder ?: visibleIds
        val fromIndex = order.indexOfFirst { it == from.key }
        val toIndex = order.indexOfFirst { it == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            dragOrder = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            haptics.tick()
        }
    }

    val totalSets = workout.exercises.sumOf { it.sets.size }
    val completedSets = workout.exercises.sumOf { e -> e.sets.count { it.completed } }

    fun kind(exerciseId: String) = definitions[exerciseId]?.kind ?: SetKind.Strength
    val labels = visible.associate { it.exerciseId to exerciseName(definitions.getValue(it.exerciseId)) }
    fun label(exerciseId: String) = labels[exerciseId].orEmpty()
    fun text(field: SetEntryField, set: WorkoutSet) = SetEntryRules.entryText(field.read(set), field, locale)

    /**
     * Ouvre le pavé sur [field] de [setId], neuf. Sur la série dont le chrono tourne, le chrono
     * s'arrête d'abord, sans valider : la durée reportée s'affiche (§ 15.18.4).
     */
    fun open(exerciseId: String, set: WorkoutSet, field: SetEntryField) {
        val timer = holdTimer?.takeIf { it.setId == set.id }
        val shown = if (timer != null) {
            val now = container.time.now().toEpochMilli()
            container.launchMutation { container.stopSetTimer(validate = false, nowMillis = now) }
            SetTimerRules.stopped(set, timer, now, validate = false)
        } else {
            set
        }
        entry.open(EntryTarget(exerciseId, set.id, field), text(field, shown))
    }

    /**
     * Non validée → validée : le repos suit les règles des superséries (§ 2.6, § 7.2, 🔄 D46 § 15.20.3 :
     * aucun repos ou repos de transition entre deux exercices liés, repos normal en fin de tour).
     */
    fun completeAndRest(exerciseId: String, setId: String) =
        container.launchMutation { container.completeSet(exerciseId, setId) }

    val restContent: @Composable () -> Unit = {
        restTimer?.let { rest ->
            LiveRestBanner(
                rest = rest,
                time = container.time,
                onMinus = { container.launchMutation { container.adjustRest(-WorkoutNotificationRules.ADJUST_SECONDS) } },
                onPlus = { container.launchMutation { container.adjustRest(WorkoutNotificationRules.ADJUST_SECONDS) } },
                onSkip = {
                    haptics.light()
                    container.launchMutation { container.skipRest() }
                },
            )
        }
    }

    LiveTemplate(
        header = { LiveSessionHeader(workout, completedSets, totalSets, container.time, onBack) },
        progress = if (totalSets > 0) {
            { SetProgress(done = completedSets, total = totalSets) }
        } else {
            null
        },
        bottom = { inset ->
            val exercise = targetExercise
            val set = targetSet
            if (target != null && exercise != null && set != null) {
                val setKind = kind(exercise.exerciseId)
                WorkoutKeypad(
                    set = set,
                    number = SetNumbering.of(exercise.sets, set.id) ?: SetNumber(warmup = false, rank = 1),
                    kind = setKind,
                    entry = entry,
                    field = target.field,
                    locale = locale,
                    bottomInset = inset,
                    onSelectField = { open(exercise.exerciseId, set, it) },
                    onDigit = { key ->
                        val next = SetEntryRules.type(entry.text, entry.fresh, key, target.field, locale) ?: return@WorkoutKeypad
                        entry.typed(next)
                        container.launchMutation { repository.updateSet(exercise.exerciseId, set.id) { SetEntryRules.apply(it, target.field, next) } }
                    },
                    onBackspace = {
                        val next = SetEntryRules.backspace(entry.text, entry.fresh)
                        entry.typed(next)
                        container.launchMutation { repository.updateSet(exercise.exerciseId, set.id) { SetEntryRules.apply(it, target.field, next) } }
                    },
                    onStep = { direction ->
                        val value = SetEntryRules.step(target.field.read(set), direction, target.field, locale) ?: return@WorkoutKeypad
                        entry.reset(SetEntryRules.entryText(value, target.field, locale))
                        container.launchMutation { repository.updateSet(exercise.exerciseId, set.id) { target.field.write(it, value) } }
                    },
                    onAction = {
                        val nextField = SetEntryRules.next(target.field, setKind)
                        when {
                            nextField != null -> open(exercise.exerciseId, set, nextField)
                            set.completed -> entry.close()
                            else -> {
                                haptics.medium()
                                completeAndRest(exercise.exerciseId, set.id)
                                // 🔄 D46 : dans une supersérie, la même série de l'exercice suivant, puis le
                                // tour suivant ; sinon la série suivante du même exercice (§ 15.20.3).
                                val following = SupersetRules.afterCompleting(visible, exercise.exerciseId, set.id).next
                                if (following != null) {
                                    val nextId = following.exercise.exerciseId
                                    open(nextId, following.set, SetEntryRules.fields(kind(nextId)).first())
                                } else {
                                    entry.close()
                                }
                            }
                        }
                    },
                    onDelete = {
                        deleteSetOf = exercise.exerciseId
                        deleteSetId = set.id
                    },
                    onHide = { entry.close() },
                    onToggleWarmup = {
                        haptics.light()
                        container.launchMutation { repository.updateSet(exercise.exerciseId, set.id) { it.copy(warmup = !it.warmup) } }
                    },
                )
            } else {
                BottomActionBar(
                    stringResource(R.string.workout_finish),
                    onClick = {
                        haptics.medium()
                        finishOpen = true
                    },
                    bottomInset = inset,
                )
            }
        },
        listState = listState,
    ) {
        item(key = "warmup") { WarmupRow(warmupDone) { warmupOpen = true } }

        if (restRunning && restAnchor == null) item(key = "rest") { restContent() }

        if (ordered.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = R.drawable.ds_ic_fitness_center,
                    title = stringResource(R.string.workout_empty_title),
                    message = stringResource(R.string.workout_empty_exercises),
                    actionLabel = stringResource(R.string.workout_add_exercise),
                    onAction = onAddExercise,
                )
            }
        }

        items(ordered, key = { it.exerciseId }) { exercise ->
            val exerciseId = exercise.exerciseId
            // Les traits de supersérie suivent l'ordre affiché, glisser-déposer compris (§ 15.20.2).
            val nextInOrder = ordered.getOrNull(ordered.indexOf(exercise) + 1)
            val linkToNext = if (nextInOrder != null && SupersetRules.isLinkedToNext(ordered, exerciseId)) {
                stringResource(R.string.superset_link_description, label(exerciseId), label(nextInOrder.exerciseId))
            } else {
                null
            }
            val setKind = kind(exerciseId)
            val reference = references[exerciseId]
            val suggestion = SessionInsights.suggestion(reference, setKind)
            ReorderableItem(reorderState, key = exerciseId) { isDragging ->
                LiveExerciseBlock(
                    name = label(exerciseId),
                    exercise = exercise,
                    kind = setKind,
                    reference = reference,
                    referenceDate = reference?.workout?.let { parseInstantOrNull(it.date, container.time.zone()) }?.let { dates.weekdayDayMonth(it) },
                    suggestion = suggestion,
                    entry = entry,
                    locale = locale,
                    restAnchor = restAnchor.takeIf { restRunning },
                    rest = restContent,
                    onOpenDetails = { onOpenHistory(exerciseId) },
                    onMore = { optionsFor = exerciseId },
                    onApplySuggestion = {
                        if (reference != null && suggestion != null) {
                            haptics.light()
                            val applied = SessionInsights.applySuggestion(exercise.sets, reference, suggestion)
                            container.launchMutation {
                                repository.updateExerciseSets(exerciseId) { SessionInsights.applySuggestion(it, reference, suggestion) }
                            }
                            // Le champ ouvert montre la nouvelle valeur.
                            val t = entry.target
                            if (t != null && t.exerciseId == exerciseId) {
                                applied.firstOrNull { it.id == t.setId }?.let { entry.reset(text(t.field, it)) }
                            }
                        }
                    },
                    onFieldClick = { set, field -> open(exerciseId, set, field) },
                    onPreviousClick = { set, previous ->
                        haptics.light()
                        container.launchMutation { repository.updateSet(exerciseId, set.id) { SessionInsights.copyPrevious(it, previous) } }
                        val t = entry.target
                        if (t != null && t.setId == set.id) entry.reset(text(t.field, SessionInsights.copyPrevious(set, previous)))
                    },
                    onCheck = { set ->
                        haptics.medium()
                        container.launchMutation {
                            // Case touchée pendant le chrono : comme « Arrêter » (§ 15.18.4).
                            if (holdTimer?.setId == set.id) {
                                container.stopSetTimer(validate = true)
                            } else {
                                container.toggleSetCompleted(exerciseId, set.id)
                            }
                        }
                    },
                    timer = holdTimer,
                    holdSeconds = holdSeconds,
                    onTimerClick = { set ->
                        if (holdTimer?.setId == set.id) {
                            haptics.medium()
                            container.launchMutation { container.stopSetTimer(validate = true) }
                        } else {
                            haptics.light()
                            container.launchMutation { container.startSetTimer(set.id) }
                        }
                    },
                    onAddSet = {
                        haptics.light()
                        container.launchMutation { repository.addSet(exerciseId) }
                    },
                    deletingSetId = deleteSetId.takeIf { deleteSetOf == exerciseId },
                    onDeleteSet = { set ->
                        deleteSetOf = exerciseId
                        deleteSetId = set.id
                    },
                    linkToNext = linkToNext,
                    modifier = if (isDragging) Modifier.background(Studio.colors.surfaceRaised, Studio.shapes.surface) else Modifier,
                    headerModifier = Modifier.longPressDraggableHandle(
                        onDragStarted = { haptics.light() },
                        onDragStopped = {
                            dragOrder?.let { order -> container.launchMutation { repository.reorderExercises(order) } }
                            dragOrder = null
                        },
                    ),
                )
            }
        }

        if (ordered.isNotEmpty()) {
            item(key = "add") {
                StudioButton(
                    stringResource(R.string.workout_add_exercise),
                    onAddExercise,
                    Modifier.fillMaxWidth(),
                    variant = ButtonVariant.Secondary,
                    icon = R.drawable.ds_ic_add,
                )
            }
        }
    }

    if (pickerOpen) {
        val available = remember(customExercises) { exerciseDefinitions(customExercises).filterNot { it.archived } }
        ExercisePickerSheet(
            title = stringResource(R.string.workout_add_exercise),
            definitions = available,
            addedIds = workout.exercises.mapTo(HashSet()) { it.exerciseId },
            onAdd = { definition -> container.launchMutation { repository.addExerciseToWorkout(definition.id) } },
            onDismiss = { pickerOpen = false },
            custom = CustomExerciseActions(
                create = { name, group, muscles, type -> container.launchMutation { repository.addCustomExercise(name, group, muscles, type) } },
                update = { id, name, group, muscles, type -> container.launchMutation { repository.updateCustomExercise(id, name, group, muscles, type) } },
                delete = { id -> container.launchMutation { repository.deleteCustomExercise(id) } },
            ),
        )
    }

    if (warmupOpen) {
        StudioBottomSheet(onDismissRequest = { warmupOpen = false }) { inset ->
            WarmupSheetContent(
                done = warmupDone,
                onToggle = { index ->
                    haptics.light()
                    warmupDone = warmupDone xor (1 shl index)
                },
                onClose = { warmupOpen = false },
                bottomInset = inset,
            )
        }
    }

    optionsFor?.let { exerciseId ->
        val exercise = byId[exerciseId]
        if (exercise == null) {
            optionsFor = null
        } else {
            // 🔄 D46 (§ 15.20.1) : superséries entre exercices affichés, dans l'ordre de la séance.
            val partners = SupersetRules.groupOf(visible, exerciseId)?.filter { it.exerciseId != exerciseId }
            StudioBottomSheet(onDismissRequest = { optionsFor = null }) { inset ->
                ExerciseOptionsSheetContent(
                    name = label(exerciseId),
                    note = exercise.note.orEmpty(),
                    onNoteChange = { note -> container.launchMutation { repository.updateExerciseNote(exerciseId, note) } },
                    onRemove = {
                        optionsFor = null
                        removeFor = exerciseId
                    },
                    onClose = { optionsFor = null },
                    bottomInset = inset,
                    subtitle = partners?.let { list -> stringResource(R.string.superset_with, list.joinToString(", ") { label(it.exerciseId) }) },
                    onLinkNext = if (SupersetRules.canLinkToNext(visible, exerciseId)) {
                        {
                            haptics.light()
                            optionsFor = null
                            container.launchMutation { repository.linkToNext(exerciseId) }
                        }
                    } else {
                        null
                    },
                    onUnlink = if (partners != null) {
                        {
                            haptics.light()
                            optionsFor = null
                            container.launchMutation { repository.unlink(exerciseId) }
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }

    removeFor?.let { exerciseId ->
        ConfirmSheet(
            title = stringResource(R.string.exercise_card_remove_confirm, label(exerciseId)),
            message = stringResource(R.string.workout_exercise_remove_message),
            confirmLabel = stringResource(R.string.exercise_card_remove),
            dismissLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                haptics.medium()
                removeFor = null
                container.launchMutation { repository.removeExerciseFromWorkout(exerciseId) }
            },
            onDismiss = { removeFor = null },
        )
    }

    val deleteExercise = deleteSetOf
    val deleteSet = deleteSetId
    if (deleteExercise != null && deleteSet != null) {
        val number = byId[deleteExercise]?.sets?.let { SetNumbering.of(it, deleteSet) } ?: SetNumber(warmup = false, rank = 0)
        ConfirmSheet(
            title = stringResource(if (number.warmup) R.string.workout_delete_warmup_title else R.string.workout_delete_set_title, number.rank),
            message = stringResource(R.string.workout_delete_set_message),
            confirmLabel = stringResource(R.string.common_delete),
            dismissLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                haptics.medium()
                deleteSetOf = null
                deleteSetId = null
                // Le pavé se ferme seul s'il était sur cette série (sa série disparaît), § 15.22.2.
                container.launchMutation { repository.removeSet(deleteExercise, deleteSet) }
            },
            onDismiss = {
                deleteSetOf = null
                deleteSetId = null
            },
        )
    }

    if (finishOpen) {
        val hasCompleted = WorkoutRules.hasCompletedSet(workout)
        val minutes = parseInstantOrNull(workout.date, container.time.zone())
            ?.let { ((container.time.now().toEpochMilli() - it.toEpochMilli()) / 60_000L).toInt().coerceAtLeast(0) } ?: 0
        ConfirmSheet(
            title = stringResource(if (hasCompleted) R.string.workout_finish_confirm else R.string.workout_abandon_title),
            message = if (hasCompleted) {
                pluralStringResource(R.plurals.workout_finish_message, completedSets, completedSets, WorkoutStats.formatDuration(minutes))
            } else {
                stringResource(R.string.workout_finish_empty)
            },
            confirmLabel = stringResource(if (hasCompleted) R.string.workout_finish_short else R.string.workout_abandon),
            dismissLabel = stringResource(R.string.workout_continue),
            onConfirm = {
                if (hasCompleted) haptics.success() else haptics.warning()
                finishOpen = false
                // La séance terminée garde son id (§ 3.3) : son résumé s'ouvre (§ 15.12).
                onFinished(workout.id.takeIf { hasCompleted })
                // Termine (ou abandonne, sans série validée) après avoir quitté l'écran (§ 3.3) ; le
                // repos en cours s'arrête aussi (§ 7.2) et la notification de séance est retirée.
                container.launchMutation { container.endWorkout() }
            },
            onDismiss = { finishOpen = false },
        )
    }
}

/**
 * En-tête en direct : nom, « 78,4 kg · 2 / 16 séries » (poids de la séance, sinon la dernière pesée
 * connue, omis sans aucun poids, § 15.13.1), chrono `m:ss` rafraîchi chaque seconde.
 */
@Composable
private fun LiveSessionHeader(workout: Workout, completed: Int, total: Int, time: TimeSource, onCollapse: () -> Unit) {
    val weight = rememberSessionWeight(workout)
    val start = remember(workout.date) { parseInstantOrNull(workout.date, time.zone())?.toEpochMilli() }
    val now = rememberSecondTicker(time)
    val elapsed = if (start == null) 0L else ((now - start) / 1_000L).coerceAtLeast(0L)
    LiveHeader(
        title = workoutDisplayName(workout),
        subtitle = if (weight != null) {
            pluralStringResource(R.plurals.workout_subtitle, total, formatNumber(weight), completed, total)
        } else {
            pluralStringResource(R.plurals.workout_subtitle_no_weight, total, completed, total)
        },
        elapsed = clock(elapsed),
        onCollapse = onCollapse,
    )
}

/** Bandeau de repos (§ 15.7.1) : temps restant, total, temps écoulé, −30 s / +30 s / Passer. */
@Composable
private fun LiveRestBanner(rest: RestTimerState, time: TimeSource, onMinus: () -> Unit, onPlus: () -> Unit, onSkip: () -> Unit) {
    val now = rememberSecondTicker(time)
    val remainingMs = (rest.endsAt - now).coerceAtLeast(0L)
    // Arrondi au-dessus : « 0:01 » jusqu'à la fin, jamais « 0:00 » pendant le repos.
    val remaining = (remainingMs + 999L) / 1_000L
    val total = rest.total.coerceAtLeast(1)
    RestBanner(
        label = stringResource(R.string.rest_timer_label),
        remaining = clock(remaining),
        total = stringResource(R.string.workout_rest_total, clock(rest.total.toLong())),
        progress = (1f - remainingMs / (total * 1_000f)).coerceIn(0f, 1f),
        minusLabel = stringResource(R.string.workout_notif_minus_30),
        plusLabel = stringResource(R.string.workout_notif_plus_30),
        skipLabel = stringResource(R.string.rest_timer_skip),
        onMinus = onMinus,
        onPlus = onPlus,
        onSkip = onSkip,
    )
}

/** Sans séance en cours (après la fin, ou lien périmé) : état vide et retour. */
@Composable
private fun NoActiveWorkout(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Studio.colors.background), contentAlignment = Alignment.Center) {
        EmptyState(
            icon = R.drawable.ds_ic_fitness_center,
            title = stringResource(R.string.workout_no_active),
            message = stringResource(R.string.workout_no_active_message),
            actionLabel = stringResource(R.string.common_back),
            onAction = onBack,
        )
    }
}

