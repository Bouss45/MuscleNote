package com.musclenote.android.data.repository

import com.musclenote.android.data.AppContainer
import com.musclenote.android.data.backup.AppJson
import com.musclenote.android.data.catalog.MuscleSelection
import com.musclenote.android.data.model.ExerciseType
import com.musclenote.android.data.model.Muscle
import com.musclenote.android.data.model.MuscleGroup
import com.musclenote.android.data.model.PresetId
import com.musclenote.android.data.model.Workout
import com.musclenote.android.data.model.WorkoutExercise
import com.musclenote.android.data.model.WorkoutSet
import com.musclenote.android.data.storage.DataFiles
import com.musclenote.android.data.util.TimeSource
import com.musclenote.android.data.workout.CustomExerciseDeletion
import com.musclenote.android.data.workout.SetNumber
import com.musclenote.android.data.workout.SetNumbering
import com.musclenote.android.data.workout.SupersetRules
import com.musclenote.android.data.workout.WorkoutEnd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * Mutations du dépôt des séances et leur persistance (§ 3.1 – 3.4, § 3.9, § 4.2). Chaque bloc
 * `coroutineScope { … }` attend les écritures qu'il a lancées ; un nouveau dépôt qui relit le
 * disque joue le rôle d'un redémarrage de l'app.
 */
class WorkoutRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private var clock: Instant = Instant.parse("2026-03-14T17:00:00Z")
    private val time = object : TimeSource {
        override fun now(): Instant = clock
        override fun zone(): ZoneId = ZoneId.of("Europe/Paris")
    }

    private val dataDir get() = File(tmp.root, "data")
    private val currentFile get() = File(dataDir, "current_workout.json")
    private var nextId = 0

    private suspend fun CoroutineScope.repository(): WorkoutRepository {
        val files = DataFiles(dataDir, this, Dispatchers.IO)
        return WorkoutRepository(files.workouts, files.exercises, files.currentWorkout, time) { "id-${++nextId}" }
            .also { it.load() }
    }

    private fun writeHistory(vararg workouts: Workout) {
        dataDir.mkdirs()
        File(dataDir, "workouts.json").writeText(AppJson.storage.encodeToString(ListSerializer(Workout.serializer()), workouts.toList()))
    }

    private fun pastPush() = Workout(
        id = "past",
        name = "Push",
        preset = PresetId.Push,
        date = "2026-03-12T17:00:00.000Z",
        bodyWeight = 79.0,
        exercises = listOf(WorkoutExercise("bench", "Prise serrée", listOf(WorkoutSet("s1", 8, 80.0, true)))),
        durationMinutes = 60,
    )

    private fun WorkoutRepository.sets(exerciseId: String): List<WorkoutSet> =
        currentWorkout.value!!.exercises.first { it.exerciseId == exerciseId }.sets

    /** Séance en cours avec un soulevé de terre (absent de l'historique) et une série, validée ou non. */
    private suspend fun WorkoutRepository.startWithOneSet(completed: Boolean) {
        startWorkout(80.0, null, "Haut du corps")
        addExerciseToWorkout(LIFT)
        addSet(LIFT)
        if (completed) toggleSetCompleted(LIFT, sets(LIFT).single().id)
    }

    private companion object {
        const val LIFT = "deadlift"
    }

    // ─── § 3.1 : démarrer ────────────────────────────────────────────────────────

    @Test
    fun `une séance démarrée est pré-remplie, exposée et enregistrée`() = runBlocking<Unit> {
        writeHistory(pastPush())
        val started = coroutineScope {
            val repo = repository()
            val started = repo.startWorkout(78.5, PresetId.Push, "Push")
            assertEquals(started, repo.currentWorkout.value)
            assertEquals("Prise serrée", started.exercises.single().note)
            assertEquals(listOf(WorkoutSet("id-2", 8, 80.0, false)), started.exercises.single().sets)
            started
        }
        // Écriture différée faite ; relue par un « nouveau processus ».
        assertTrue(currentFile.exists())
        coroutineScope { assertEquals(started, repository().currentWorkout.value) }
    }

    @Test
    fun `l'écriture de la séance en cours peut être forcée`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Bras")
            repo.flushPendingWrites()
            assertTrue(currentFile.readText().contains("\"name\":\"Bras\""))
        }
    }

    // ─── § 3.3 : terminer ou abandonner ─────────────────────────────────────────

    @Test
    fun `terminer une séance l'ajoute en tête de l'historique avec sa durée et toutes ses séries`() = runBlocking<Unit> {
        writeHistory(pastPush())
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = true)
            repo.addSet(LIFT) // seconde série, non validée
            clock = clock.plusSeconds(65 * 60)

            val end = repo.endWorkout()

            assertTrue(end is WorkoutEnd.Finished)
            assertNull(repo.currentWorkout.value)
            assertEquals(listOf("id-1", "past"), repo.workouts.value.map { it.id })
            val finished = repo.workouts.value.first()
            assertEquals(65, finished.durationMinutes)
            assertEquals(listOf(true, false), finished.exercises.single().sets.map { it.completed })
        }
        assertFalse(currentFile.exists())
        coroutineScope {
            val repo = repository()
            assertNull(repo.currentWorkout.value)
            assertEquals(listOf("id-1", "past"), repo.workouts.value.map { it.id })
        }
    }

    @Test
    fun `terminer une séance sans série validée l'abandonne sans historique`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            assertEquals(WorkoutEnd.Abandoned, repo.endWorkout())
            assertNull(repo.currentWorkout.value)
            assertTrue(repo.workouts.value.isEmpty())
            assertNull(repo.endWorkout())
        }
        assertFalse(currentFile.exists())
        assertFalse(File(dataDir, "workouts.json").exists())
    }

    // ─── § 3.4 : finalisation au retour au premier plan ───────────────────────────

    @Test
    fun `au retour au premier plan une séance de plus de 24 h est finalisée sans durée`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = true)
            clock = clock.plusSeconds(23 * 3_600)
            assertNull(repo.finalizeStaleSession())
            assertNotNull(repo.currentWorkout.value)

            clock = clock.plusSeconds(2 * 3_600)
            val end = repo.finalizeStaleSession()

            assertTrue(end is WorkoutEnd.Finished)
            assertNull(repo.currentWorkout.value)
            assertNull(repo.workouts.value.single().durationMinutes)
        }
        assertFalse(currentFile.exists())
    }

    @Test
    fun `au retour au premier plan une séance de plus de 24 h sans série validée est abandonnée`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            clock = clock.plusSeconds(25 * 3_600)
            assertEquals(WorkoutEnd.Abandoned, repo.finalizeStaleSession())
            assertNull(repo.currentWorkout.value)
            assertTrue(repo.workouts.value.isEmpty())
        }
    }

    // ─── Séances terminées : date, suppression, édition ───────────────────────────────

    private fun pastLegs() = pastPush().copy(id = "legs", name = "Legs", preset = PresetId.Legs, date = "2026-03-10T17:00:00.000Z")

    @Test
    fun `changer la date d'une séance retrie l'historique et l'enregistre`() = runBlocking<Unit> {
        writeHistory(pastLegs(), pastPush()) // 10 puis 12 mars : ordre volontairement faux
        coroutineScope {
            val repo = repository()
            assertEquals(listOf("past", "legs"), repo.workouts.value.map { it.id })
            repo.updateWorkoutDate("past", Instant.parse("2026-03-01T09:30:00Z"))
            assertEquals(listOf("legs", "past"), repo.workouts.value.map { it.id })
            assertEquals("2026-03-01T09:30:00.000Z", repo.workouts.value.last().date)
        }
        coroutineScope { assertEquals(listOf("legs", "past"), repository().workouts.value.map { it.id }) }
    }

    @Test
    fun `supprimer une séance terminée l'enlève de l'historique`() = runBlocking<Unit> {
        writeHistory(pastPush(), pastLegs())
        coroutineScope {
            val repo = repository()
            repo.deleteWorkout("legs")
            repo.deleteWorkout("inconnue")
            assertEquals(listOf("past"), repo.workouts.value.map { it.id })
        }
        coroutineScope { assertEquals(listOf("past"), repository().workouts.value.map { it.id }) }
    }

    @Test
    fun `l'éditeur remplace exercices, nom et préréglage, et garde l'ancien poids si le nouveau est nul`() = runBlocking<Unit> {
        writeHistory(pastPush())
        val exercises = listOf(WorkoutExercise("ohp", sets = listOf(WorkoutSet("e1", 5, 50.0, true))))
        coroutineScope {
            val repo = repository()
            repo.patchWorkout("past", exercises, bodyWeight = 0.0, name = " Épaules / Mollets ", preset = null)
            val patched = repo.workouts.value.single()
            assertEquals(exercises, patched.exercises)
            assertEquals(79.0, patched.bodyWeight, 0.0)
            assertEquals("Épaules / Mollets", patched.name)
            assertNull(patched.preset)
            // Date et durée inchangées.
            assertEquals(pastPush().date, patched.date)
            assertEquals(60, patched.durationMinutes)

            repo.patchWorkout("past", exercises, bodyWeight = 81.5, name = "Pull", preset = PresetId.Pull)
            assertEquals(81.5, repo.workouts.value.single().bodyWeight, 0.0)
            assertEquals(PresetId.Pull, repo.workouts.value.single().preset)
            repo.patchWorkout("inconnue", emptyList(), 70.0, "X", null)
        }
        coroutineScope { assertEquals(PresetId.Pull, repository().workouts.value.single().preset) }
    }

    @Test
    fun `un ancien fichier relit une séance perso au nom d'un préréglage rattachée, nom gardé`() = runBlocking<Unit> {
        // 🔄 D45 (§ 15.19.2) : rattachement en mémoire, le fichier n'est réécrit qu'à la prochaine écriture.
        val custom = pastPush().copy(id = "upper", name = "haut du corps", preset = null, date = "2026-03-13T17:00:00.000Z")
        val free = pastPush().copy(id = "free", name = "Bras / Abdos", preset = null, date = "2026-03-11T17:00:00.000Z")
        writeHistory(custom, pastPush(), free)
        dataDir.mkdirs()
        currentFile.writeText(AppJson.storage.encodeToString(Workout.serializer(), custom.copy(id = "cur", name = "Abs", date = "2026-03-14T16:30:00.000Z")))
        val before = File(dataDir, "workouts.json").readText()
        coroutineScope {
            val repo = repository()
            assertEquals(listOf(PresetId.UpperBody, PresetId.Push, null), repo.workouts.value.map { it.preset })
            assertEquals(listOf("haut du corps", "Push", "Bras / Abdos"), repo.workouts.value.map { it.name })
            assertEquals(PresetId.Abs, repo.currentWorkout.value!!.preset)
            assertEquals("Abs", repo.currentWorkout.value!!.name)
        }
        // Lecture seule : fichier intact, rien de mis de côté.
        assertEquals(before, File(dataDir, "workouts.json").readText())
        assertTrue(dataDir.listFiles()!!.none { "corrupt" in it.name })
    }

    @Test
    fun `démarrer avec un nom perso de préréglage démarre ce préréglage, pré-rempli de l'ancienne séance perso`() = runBlocking<Unit> {
        writeHistory(pastPush().copy(id = "upper", name = "Haut du corps", preset = null))
        coroutineScope {
            val repo = repository()
            val started = repo.startWorkout(80.0, PresetId.UpperBody, "Haut du corps")
            assertEquals(PresetId.UpperBody, started.preset)
            assertEquals(listOf("bench"), started.exercises.map { it.exerciseId })
            // Une nouvelle séance remplace la séance en cours.
            val typed = repo.startWorkout(80.0, null, " fessiers ")
            assertEquals(PresetId.Glutes, typed.preset)
            assertEquals("fessiers", typed.name)
        }
    }

    // ─── Séance en cours ─────────────────────────────────────────────────────────

    @Test
    fun `une série ajoutée suit le groupe de l'exercice et la dernière série`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val rower = repo.addCustomExercise("Rameur", MuscleGroup.Cardio)!!
            repo.startWorkout(80.0, null, "Mix")
            repo.addExerciseToWorkout(rower.id)
            repo.addSet(rower.id)
            val cardio = repo.sets(rower.id).single()
            assertEquals(WorkoutSet(cardio.id, 0, 0.0, false, duration = 30.0, distance = 0.0, speed = 0.0, incline = 0.0), cardio)

            repo.addExerciseToWorkout("bench")
            repo.addSet("bench")
            val first = repo.sets("bench").single()
            assertEquals(WorkoutSet(first.id, 10, 20.0, false), first)
            repo.updateSet("bench", first.id) { it.copy(weight = 62.5) }
            repo.addSet("bench")
            assertEquals(listOf(62.5, 62.5), repo.sets("bench").map { it.weight })

            repo.removeSet("bench", first.id)
            assertEquals(1, repo.sets("bench").size)
            repo.removeExerciseFromWorkout(rower.id)
            assertEquals(listOf("bench"), repo.currentWorkout.value!!.exercises.map { it.exerciseId })
        }
    }

    @Test
    fun `valider une série bascule son état`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            val id = repo.sets(LIFT).single().id
            assertEquals(true, repo.toggleSetCompleted(LIFT, id))
            assertEquals(false, repo.toggleSetCompleted(LIFT, id))
            assertNull(repo.toggleSetCompleted(LIFT, "inconnue"))
        }
    }

    @Test
    fun `valider depuis la notification valide la prochaine série et donne son exercice`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Haut du corps")
            repo.addExerciseToWorkout(LIFT)
            repo.addSet(LIFT)
            repo.addSet(LIFT)
            assertTrue(repo.hasNextSet())
            assertEquals(LIFT, repo.completeNextSet())
            assertEquals(listOf(true, false), repo.sets(LIFT).map { it.completed })
            assertEquals(LIFT, repo.completeNextSet())
            assertFalse(repo.hasNextSet())
            assertNull(repo.completeNextSet())
            assertEquals(listOf(true, true), repo.sets(LIFT).map { it.completed })
        }
        // Enregistrée comme une validation dans l'écran.
        coroutineScope { assertEquals(listOf(true, true), repository().sets(LIFT).map { it.completed }) }
    }

    @Test
    fun `valider une série depuis le pavé ne la dévalide jamais`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            val id = repo.sets(LIFT).single().id
            assertTrue(repo.completeSet(LIFT, id))
            assertTrue(repo.sets(LIFT).single().completed)
            // Déjà validée : rien ne change, pas de nouveau repos.
            assertFalse(repo.completeSet(LIFT, id))
            assertTrue(repo.sets(LIFT).single().completed)
            assertFalse(repo.completeSet(LIFT, "inconnue"))
        }
        coroutineScope { assertTrue(repository().sets(LIFT).single().completed) }
    }

    @Test
    fun `les séries d'un exercice changent d'un coup (suggestion de charge)`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            repo.addSet(LIFT)
            repo.updateExerciseSets(LIFT) { sets -> sets.map { it.copy(weight = it.weight + 2.5) } }
            assertEquals(listOf(22.5, 22.5), repo.sets(LIFT).map { it.weight })
        }
        coroutineScope { assertEquals(listOf(22.5, 22.5), repository().sets(LIFT).map { it.weight }) }
    }

    @Test
    fun `sans séance en cours il n'y a rien à valider`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            assertFalse(repo.hasNextSet())
            assertNull(repo.completeNextSet())
        }
    }

    @Test
    fun `la note est enregistrée et une note vidée est retirée`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = false)
            repo.updateExerciseNote(LIFT, "Dos plat")
            assertEquals("Dos plat", repo.currentWorkout.value!!.exercises.single().note)
            repo.updateExerciseNote(LIFT, "")
            assertNull(repo.currentWorkout.value!!.exercises.single().note)
        }
    }

    @Test
    fun `réordonner change l'ordre des exercices de la séance`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Pecs")
            listOf("bench", "fly", "dips").forEach { repo.addExerciseToWorkout(it) }
            repo.addExerciseToWorkout("bench") // déjà présent : rien
            repo.reorderExercises(listOf("dips", "bench", "fly"))
            assertEquals(listOf("dips", "bench", "fly"), repo.currentWorkout.value!!.exercises.map { it.exerciseId })
        }
    }

    @Test
    fun `les mutations lancées depuis l'UI s'appliquent dans l'ordre des appels`() = runBlocking<Unit> {
        val container = AppContainer(dataDir, time).also { it.awaitReady() }
        val repo = container.workouts
        repo.startWithOneSet(completed = false)
        val setId = repo.sets(LIFT).single().id
        // Un rechargement garde le verrou du dépôt pendant ses lectures : les frappes suivantes
        // attendent leur tour.
        val reload = container.launchMutation { repo.load() }
        val keystrokes = (1..30).map { reps ->
            container.launchMutation { repo.updateSet(LIFT, setId) { it.copy(reps = reps) } }
        }
        (keystrokes + reload).joinAll()
        assertEquals(30, repo.sets(LIFT).single().reps)
    }

    // ─── § 3.9 : exercices perso ───────────────────────────────────────────────────

    @Test
    fun `un exercice perso utilisé dans l'historique est archivé, pas supprimé`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val hipThrust = repo.addCustomExercise("  Hip thrust ", MuscleGroup.Jambes)!!
            assertEquals("Hip thrust", hipThrust.name)
            repo.startWorkout(80.0, null, "Jambes")
            repo.addExerciseToWorkout(hipThrust.id) // référencé même sans série
            repo.addExerciseToWorkout("squat")
            repo.addSet("squat")
            repo.toggleSetCompleted("squat", repo.sets("squat").single().id)
            repo.endWorkout()

            assertEquals(CustomExerciseDeletion.Archived, repo.deleteCustomExercise(hipThrust.id))
            assertTrue(repo.customExercises.value.single().archived)
        }
        coroutineScope { assertTrue(repository().customExercises.value.single().archived) }
    }

    @Test
    fun `un exercice perso seulement dans la séance en cours est archivé`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val shrug = repo.addCustomExercise("Shrug", MuscleGroup.Dos)!!
            repo.startWorkout(80.0, null, "Dos")
            repo.addExerciseToWorkout(shrug.id)
            assertEquals(CustomExerciseDeletion.Archived, repo.deleteCustomExercise(shrug.id))
            // L'archivage n'est jamais défait par une modification.
            assertTrue(repo.updateCustomExercise(shrug.id, "Shrug haltères", MuscleGroup.Epaules))
            assertEquals(listOf(true), repo.customExercises.value.map { it.archived })
            assertEquals("Shrug haltères", repo.customExercises.value.single().name)
        }
    }

    @Test
    fun `un exercice perso jamais utilisé est supprimé`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val a = repo.addCustomExercise("A", MuscleGroup.Biceps)!!
            val b = repo.addCustomExercise("B", MuscleGroup.Triceps)!!
            assertEquals(CustomExerciseDeletion.Deleted, repo.deleteCustomExercise(a.id))
            assertEquals(listOf(b), repo.customExercises.value)
            assertNull(repo.deleteCustomExercise(a.id))
        }
        coroutineScope { assertEquals(listOf("B"), repository().customExercises.value.map { it.name }) }
    }

    @Test
    fun `les exercices intégrés ne sont ni modifiables ni supprimables, un nom vide ne fait rien`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            assertNull(repo.deleteCustomExercise("bench"))
            assertFalse(repo.updateCustomExercise("bench", "Couché", MuscleGroup.Pecs))
            assertNull(repo.addCustomExercise("   ", MuscleGroup.Dos))
            val curl = repo.addCustomExercise("Curl pupitre", MuscleGroup.Biceps)!!
            assertFalse(repo.updateCustomExercise(curl.id, " ", MuscleGroup.Dos))
            assertEquals(listOf(curl), repo.customExercises.value)
        }
    }

    // ─── § 15.17 : muscles d'un exercice perso (🔄 D43) ───────────────────────────

    private val exercisesFile get() = File(dataDir, "exercises.json")

    @Test
    fun `un exercice perso garde ses muscles, remis en ordre, et les relit au redémarrage`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val muscles = MuscleSelection.of(
                primary = listOf(Muscle.Fessiers),
                secondary = listOf(Muscle.Adducteurs, Muscle.IschioJambiers, Muscle.Fessiers),
            )
            val hipThrust = repo.addCustomExercise("Hip thrust", MuscleGroup.Jambes, muscles)!!
            assertEquals(listOf(Muscle.Fessiers), hipThrust.primaryMuscles)
            assertEquals(listOf(Muscle.IschioJambiers, Muscle.Adducteurs), hipThrust.secondaryMuscles)
            // Sans muscles donnés, la modification les garde.
            assertTrue(repo.updateCustomExercise(hipThrust.id, "Hip thrust barre", MuscleGroup.Jambes))
            assertEquals(listOf(Muscle.Fessiers), repo.customExercises.value.single().primaryMuscles)
        }
        coroutineScope {
            val repo = repository()
            val reread = repo.customExercises.value.single()
            assertEquals("Hip thrust barre", reread.name)
            assertEquals(listOf(Muscle.IschioJambiers, Muscle.Adducteurs), reread.secondaryMuscles)
            // Les muscles se changent, ou se retirent tous.
            assertTrue(repo.updateCustomExercise(reread.id, reread.name, reread.muscleGroup, MuscleSelection(primary = listOf(Muscle.Quadriceps))))
            assertEquals(listOf(Muscle.Quadriceps), repo.customExercises.value.single().primaryMuscles)
            assertEquals(emptyList<Muscle>(), repo.customExercises.value.single().secondaryMuscles)
            assertTrue(repo.updateCustomExercise(reread.id, reread.name, reread.muscleGroup, MuscleSelection()))
        }
        coroutineScope {
            val reread = repository().customExercises.value.single()
            assertEquals(emptyList<Muscle>(), reread.primaryMuscles + reread.secondaryMuscles)
            // Vides, les champs ne sont pas écrits.
            assertFalse(exercisesFile.readText().contains("Muscles"))
        }
    }

    @Test
    fun `un ancien fichier d'exercices sans muscles se relit tel quel`() = runBlocking<Unit> {
        dataDir.mkdirs()
        exercisesFile.writeText("""[{"id":"c1","name":"Shrug","muscleGroup":"dos"},{"id":"c2","name":"Hip thrust","muscleGroup":"jambes","archived":true}]""")
        coroutineScope {
            val exercises = repository().customExercises.value
            assertEquals(listOf("Shrug", "Hip thrust"), exercises.map { it.name })
            assertEquals(listOf(false, true), exercises.map { it.archived })
            assertTrue(exercises.all { it.primaryMuscles.isEmpty() && it.secondaryMuscles.isEmpty() })
        }
    }

    @Test
    fun `des muscles invalides dans le fichier sont écartés sans perdre les exercices`() = runBlocking<Unit> {
        dataDir.mkdirs()
        exercisesFile.writeText(
            """[{"id":"c1","name":"A","muscleGroup":"dos","primaryMuscles":["triceps","inconnu","pectoraux","triceps"],"secondaryMuscles":"biceps"},""" +
                """{"id":"c2","name":"B","muscleGroup":"dos","primaryMuscles":["biceps"],"secondaryMuscles":["biceps","avant-bras",3]}]""",
        )
        coroutineScope {
            val exercises = repository().customExercises.value
            assertEquals(listOf("c1", "c2"), exercises.map { it.id })
            assertEquals(listOf(Muscle.Pectoraux, Muscle.Triceps), exercises[0].primaryMuscles)
            assertEquals(emptyList<Muscle>(), exercises[0].secondaryMuscles)
            assertEquals(listOf(Muscle.Biceps), exercises[1].primaryMuscles)
            assertEquals(listOf(Muscle.AvantBras), exercises[1].secondaryMuscles)
        }
        // Le fichier n'a pas été mis de côté comme illisible.
        assertTrue(exercisesFile.exists())
        assertTrue(dataDir.listFiles()!!.none { it.name.contains("corrupt") })
    }

    // ─── Exercices au temps (§ 15.18, 🔄 D44) ───────────────────────────────────

    @Test
    fun `le type d'un exercice perso est enregistré, modifiable et relu`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val hold = repo.addCustomExercise("Tenue en L", MuscleGroup.Abdos, type = ExerciseType.Timed)!!
            assertEquals(ExerciseType.Timed, hold.type)
            val shrug = repo.addCustomExercise("Shrug", MuscleGroup.Dos)!!
            assertEquals(ExerciseType.Reps, shrug.type)
            assertTrue(repo.updateCustomExercise(shrug.id, "Shrug", MuscleGroup.Dos, type = ExerciseType.Timed))
            // Sans type, la modification garde celui enregistré.
            assertTrue(repo.updateCustomExercise(hold.id, "Tenue en L", MuscleGroup.Abdos))
        }
        coroutineScope {
            assertEquals(listOf(ExerciseType.Timed, ExerciseType.Timed), repository().customExercises.value.map { it.type })
        }
        // Le type par défaut n'est pas écrit.
        assertFalse(exercisesFile.readText().contains("\"reps\""))
    }

    @Test
    fun `une série ajoutée à un exercice au temps a une durée, le cardio reste cardio`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            val cardioTimed = repo.addCustomExercise("Corde", MuscleGroup.Cardio, type = ExerciseType.Timed)!!
            repo.startWorkout(80.0, null, "Abdos")
            repo.addExerciseToWorkout("plank")
            repo.addSet("plank")
            val first = repo.sets("plank").single()
            assertEquals(WorkoutSet(first.id, 0, 0.0, false, durationSeconds = 30), first)
            repo.updateSet("plank", first.id) { it.copy(durationSeconds = 75, weight = 10.0) }
            repo.addSet("plank")
            assertEquals(listOf(75, 75), repo.sets("plank").map { it.durationSeconds })
            // Un exercice du groupe cardio reste cardio, quel que soit son type.
            repo.addExerciseToWorkout(cardioTimed.id)
            repo.addSet(cardioTimed.id)
            assertEquals(30.0, repo.sets(cardioTimed.id).single().duration!!, 0.0)
            assertNull(repo.sets(cardioTimed.id).single().durationSeconds)
        }
    }

    @Test
    fun `la durée d'une série au temps est enregistrée par le chrono, validée ou non`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Abdos")
            repo.addExerciseToWorkout("plank")
            repo.addSet("plank")
            repo.addSet("plank")
            val (a, b) = repo.sets("plank")
            assertEquals("plank", repo.recordHold(a.id, 62, validate = true))
            assertEquals(WorkoutSet(a.id, 0, 0.0, true, durationSeconds = 62), repo.sets("plank")[0])
            // Sans validation : la durée seulement, rien à lancer.
            assertNull(repo.recordHold(b.id, 40, validate = false))
            assertEquals(WorkoutSet(b.id, 0, 0.0, false, durationSeconds = 40), repo.sets("plank")[1])
            // Série déjà validée : la durée change, le repos ne repart pas.
            assertNull(repo.recordHold(a.id, 70, validate = true))
            assertEquals(70, repo.sets("plank")[0].durationSeconds)
            assertNull(repo.recordHold("absente", 10, validate = true))
        }
    }

    @Test
    fun `des valeurs inattendues dans les fichiers sont relues sans perdre la séance`() = runBlocking<Unit> {
        dataDir.mkdirs()
        File(dataDir, "workouts.json").writeText(
            """[{"id":"w1","name":"Abdos","date":"2026-03-12T17:00:00.000Z","bodyWeight":0,"durationMinutes":20,"exercises":[{"exerciseId":"plank","sets":[""" +
                """{"id":"a","reps":0,"weight":0,"completed":true,"durationSeconds":62.5},""" +
                """{"id":"b","reps":0,"weight":0,"completed":true,"durationSeconds":"x"},""" +
                """{"id":"c","reps":0,"weight":0,"completed":true,"durationSeconds":-3},""" +
                """{"id":"d","reps":12,"weight":0,"completed":true}]}]}]""",
        )
        exercisesFile.writeText("""[{"id":"c1","name":"A","muscleGroup":"dos","type":"distance"},{"id":"c2","name":"B","muscleGroup":"abdos","type":"timed"}]""")
        coroutineScope {
            val repo = repository()
            assertEquals(listOf(63, null, 0, null), repo.workouts.value.single().exercises.single().sets.map { it.durationSeconds })
            assertEquals(listOf(ExerciseType.Reps, ExerciseType.Timed), repo.customExercises.value.map { it.type })
        }
        assertTrue(dataDir.listFiles()!!.none { it.name.contains("corrupt") })
    }

    // ─── § 15.22 (🔄 D48) : supprimer une série en séance ────────────────────────

    @Test
    fun `une série supprimée n'est pas reprise par la séance suivante du même type`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, PresetId.Legs, "Legs")
            repo.addExerciseToWorkout(LIFT)
            repeat(4) { repo.addSet(LIFT) }
            repo.sets(LIFT).forEach { repo.toggleSetCompleted(LIFT, it.id) }
            repo.removeSet(LIFT, repo.sets(LIFT)[1].id)
            assertTrue(repo.endWorkout() is WorkoutEnd.Finished)

            repo.startWorkout(80.0, PresetId.Legs, "Legs")
            assertEquals(3, repo.sets(LIFT).size)
        }
    }

    @Test
    fun `supprimer la dernière série laisse l'exercice sans série dans la séance`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWithOneSet(completed = true)
            repo.removeSet(LIFT, repo.sets(LIFT).single().id)
            assertEquals(listOf(LIFT), repo.currentWorkout.value!!.exercises.map { it.exerciseId })
            assertTrue(repo.sets(LIFT).isEmpty())
            assertEquals(WorkoutEnd.Abandoned, repo.endWorkout())
        }
    }

    @Test
    fun `supprimer une série de chauffe renumérote les séries`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Dos")
            repo.addExerciseToWorkout(LIFT)
            repeat(3) { repo.addSet(LIFT) }
            val warmup = repo.sets(LIFT).first().id
            repo.updateSet(LIFT, warmup) { it.copy(warmup = true) }
            assertEquals(listOf(SetNumber(true, 1), SetNumber(false, 1), SetNumber(false, 2)), SetNumbering.of(repo.sets(LIFT)))

            repo.removeSet(LIFT, warmup)
            assertEquals(listOf(SetNumber(false, 1), SetNumber(false, 2)), SetNumbering.of(repo.sets(LIFT)))
        }
    }

    @Test
    fun `dans une supersérie l'enchaînement saute le rang supprimé`() = runBlocking<Unit> {
        coroutineScope {
            val repo = repository()
            repo.startWorkout(80.0, null, "Full")
            for (id in listOf("bench", "pullup")) {
                repo.addExerciseToWorkout(id)
                repeat(3) { repo.addSet(id) }
            }
            repo.linkToNext("bench")
            repo.removeSet("pullup", repo.sets("pullup")[1].id)

            val exercises = repo.currentWorkout.value!!.exercises
            val chain = SupersetRules.chainOrder(exercises).map { "${it.exercise.exerciseId}${it.number}" }
            assertEquals(listOf("bench1", "pullup1", "bench2", "pullup2", "bench3"), chain)
            val afterLast = SupersetRules.afterCompleting(exercises, "bench", repo.sets("bench")[2].id)
            assertFalse(afterLast.transition)
            assertNull(afterLast.next)
        }
    }
}
