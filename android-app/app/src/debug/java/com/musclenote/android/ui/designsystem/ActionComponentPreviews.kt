package com.musclenote.android.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.musclenote.android.R
import com.musclenote.android.ui.designsystem.components.AddSetRow
import com.musclenote.android.ui.designsystem.components.AlwaysPressedInteractionSource
import com.musclenote.android.ui.designsystem.components.ButtonSize
import com.musclenote.android.ui.designsystem.components.ButtonVariant
import com.musclenote.android.ui.designsystem.components.ConfirmSheetContent
import com.musclenote.android.ui.designsystem.components.EmptyState
import com.musclenote.android.ui.designsystem.components.ExerciseBlockHeader
import com.musclenote.android.ui.designsystem.components.KeypadHeader
import com.musclenote.android.ui.designsystem.components.KeypadPanel
import com.musclenote.android.ui.designsystem.components.KeypadToggle
import com.musclenote.android.ui.designsystem.components.LiveSessionCard
import com.musclenote.android.ui.designsystem.components.MiniSessionBar
import com.musclenote.android.ui.designsystem.components.NavItem
import com.musclenote.android.ui.designsystem.components.NextSessionCard
import com.musclenote.android.ui.designsystem.components.NumericKeypad
import com.musclenote.android.ui.designsystem.components.RestBanner
import com.musclenote.android.ui.designsystem.components.RestFinishedBanner
import com.musclenote.android.ui.designsystem.components.SetRow
import com.musclenote.android.ui.designsystem.components.SetField
import com.musclenote.android.ui.designsystem.components.SetRowState
import com.musclenote.android.ui.designsystem.components.SetRowTimer
import com.musclenote.android.ui.designsystem.components.SetTimerButton
import com.musclenote.android.ui.designsystem.components.SetTableHeader
import com.musclenote.android.ui.designsystem.components.StudioButton
import com.musclenote.android.ui.designsystem.components.StudioIconButton
import com.musclenote.android.ui.designsystem.components.StudioNavigationBar
import com.musclenote.android.ui.designsystem.components.StudioTextField
import com.musclenote.android.ui.designsystem.components.SupersetLink
import com.musclenote.android.ui.designsystem.components.SwipeToDelete
import com.musclenote.android.ui.designsystem.theme.Studio

/*
 * Planche « Composants 2 · Actions et saisie » (DESIGN.md § 9.2) : un aperçu par composant, avec
 * ses états, et les échantillons réutilisés par la planche complète (BoardPreviews.kt).
 */

@Composable
private fun ButtonGridRow(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(80.dp), style = Studio.typography.caption.copy(fontWeight = FontWeight.SemiBold))
        content()
    }
}

@Composable
fun ButtonSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ButtonGridRow("") {
            listOf("Normal", "Pressé", "Désactivé").forEach {
                Text(it, Modifier.weight(1f), style = Studio.typography.small, color = Studio.colors.textSecondary)
            }
        }
        ButtonGridRow("Principal") {
            StudioButton("Démarrer", {}, Modifier.weight(1f))
            StudioButton("Démarrer", {}, Modifier.weight(1f), interactionSource = AlwaysPressedInteractionSource())
            StudioButton("Démarrer", {}, Modifier.weight(1f), enabled = false)
        }
        ButtonGridRow("Secondaire") {
            StudioButton("Ajouter", {}, Modifier.weight(1f), ButtonVariant.Secondary)
            StudioButton("Ajouter", {}, Modifier.weight(1f), ButtonVariant.Secondary, interactionSource = AlwaysPressedInteractionSource())
            StudioButton("Ajouter", {}, Modifier.weight(1f), ButtonVariant.Secondary, enabled = false)
        }
        ButtonGridRow("Texte") {
            StudioButton("Annuler", {}, Modifier.weight(1f), ButtonVariant.Text)
            StudioButton("Annuler", {}, Modifier.weight(1f), ButtonVariant.Text, interactionSource = AlwaysPressedInteractionSource())
            StudioButton("Annuler", {}, Modifier.weight(1f), ButtonVariant.Text, enabled = false)
        }
        ButtonGridRow("Icône") {
            Box(Modifier.weight(1f)) { StudioIconButton(R.drawable.ds_ic_settings, "Paramètres", {}) }
            Box(Modifier.weight(1f)) {
                StudioIconButton(R.drawable.ds_ic_settings, "Paramètres", {}, interactionSource = AlwaysPressedInteractionSource())
            }
            Box(Modifier.weight(1f)) { StudioIconButton(R.drawable.ds_ic_settings, "Paramètres", {}, enabled = false) }
        }
    }
}

@Composable
fun HighlightSurfaceSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StateCaption("En direct")
        LiveSessionCard(
            liveLabel = "En cours",
            sessionName = "Push",
            elapsed = "17:48",
            actionLabel = "Reprendre",
            onAction = {},
            restLabel = "Repos",
            restTime = "1:48",
            restDetail = "développé couché, série 3",
        )
        StateCaption("Prochaine séance")
        NextSessionCard(
            caption = "Prochaine séance",
            title = "Push",
            detail = "Dernier Push il y a 7 jours · 5 exercices",
            types = listOf("Push", "Pull", "Legs", "Autre…"),
            selectedType = 0,
            onSelectType = {},
            actionLabel = "Démarrer",
            onAction = {},
        )
    }
}

@Composable
fun SetRowSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SetTableHeader("#", "Préc.", "Kg", "Reps")
        StateCaption("À faire — pré-remplie")
        SetRow("3", "80 × 8", "82,5", "8", SetRowState.Todo, "Valider la série 3", {})
        StateCaption("En saisie")
        SetRow("3", "80 × 8", "82,5", "8", SetRowState.Editing, "Valider la série 3", {})
        StateCaption("Validée")
        SetRow("1", "80 × 8", "82,5", "8", SetRowState.Done, "Série 1 validée", {})
        StateCaption("Validée avec record")
        SetRow("3", "80 × 8", "85", "8", SetRowState.DoneRecord, "Série 3 validée, record", {}, recordLabel = "Record")
        StateCaption("Ajouter une série")
        AddSetRow("Série", {})
    }
}

@Composable
fun RestBannerSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StateCaption("En cours")
        RestBanner(
            label = "Repos",
            remaining = "1:48",
            total = "sur 2:30",
            progress = 0.28f,
            minusLabel = "−30 s",
            plusLabel = "+30 s",
            skipLabel = "Passer",
            onMinus = {},
            onPlus = {},
            onSkip = {},
        )
        StateCaption("Terminé")
        RestFinishedBanner("Repos terminé", "2:30 · à toi, série 3", "Relancer", {})
    }
}

@Composable
fun EmptyStateSample() {
    EmptyState(
        R.drawable.ds_ic_straighten,
        title = "Aucune mesure pour l'instant",
        message = "Ajoute ton tour de bras ou de taille pour suivre son évolution.",
        actionLabel = "Ajouter une mesure",
        onAction = {},
    )
}

@Composable
fun BottomSheetSample() {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(Studio.shapes.surface)
            .background(Studio.colors.scrim)
            .padding(top = 40.dp),
    ) {
        ConfirmSheetContent(
            title = "Terminer la séance ?",
            message = "16 séries en 1 h 14. Tu pourras corriger le résumé ensuite.",
            confirmLabel = "Terminer",
            onConfirm = {},
            dismissLabel = "Continuer la séance",
            onDismiss = {},
        )
    }
}

@Composable
fun KeypadSample(shape: androidx.compose.ui.graphics.Shape = Studio.shapes.surface) {
    KeypadPanel(shape = shape) {
        KeypadHeader(listOf("Kg · série 3", "Reps"), selectedIndex = 0, onSelect = {}, onHide = {})
        NumericKeypad(
            onDigit = {},
            onDelete = {},
            stepDownLabel = "−2,5",
            onStepDown = {},
            stepUpLabel = "+2,5",
            onStepUp = {},
            actionLabel = "Valider la série",
            onAction = {},
            actionIcon = R.drawable.ds_ic_check,
        )
    }
}

val SampleNavItems = listOf(
    NavItem("Accueil", R.drawable.ds_ic_home, R.drawable.ds_ic_home_filled),
    NavItem("Journal", R.drawable.ds_ic_calendar_month, R.drawable.ds_ic_calendar_month_filled),
    NavItem("Progrès", R.drawable.ds_ic_monitoring, R.drawable.ds_ic_monitoring_filled),
    NavItem("Nutrition", R.drawable.ds_ic_restaurant, R.drawable.ds_ic_restaurant_filled),
)

@Composable
fun MiniBarAndNavSample() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MiniSessionBar("Push", "repos", "1:48", "Reprendre", {})
        StudioNavigationBar(SampleNavItems, selectedIndex = 0, onSelect = {})
    }
}

@StudioComponentPreviews
@Composable
private fun ButtonPreview() = StudioComponentPreview { ButtonSamples() }

@StudioComponentPreviews
@Composable
private fun HighlightSurfacePreview() = StudioComponentPreview { HighlightSurfaceSamples() }

@StudioComponentPreviews
@Composable
private fun SetRowPreview() = StudioComponentPreview { SetRowSamples() }

/** 🔄 D44 (SPEC § 15.18.4) : séries au temps, colonne Durée avec le bouton du chrono. */
@StudioComponentPreviews
@Composable
private fun SetRowTimerPreview() = StudioComponentPreview {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SetTableHeader("#", "Préc.", "Durée", "Kg")
        StateCaption("Validée — pas de bouton, sa place reste")
        SetRow("1", "1:00", "1:05", "0", SetRowState.Done, "Série 1 validée", {}, timer = SetRowTimer(SetTimerButton.None))
        StateCaption("Chrono en cours")
        SetRow("2", "1:00 · 10", "0:42", "10", SetRowState.Todo, "Valider la série 2", {}, timer = SetRowTimer(SetTimerButton.Stop, "Arrêter le chrono, série 2"))
        StateCaption("À faire — autre chrono en cours")
        SetRow("3", "—", "1:00", "0", SetRowState.Todo, "Valider la série 3", {}, timer = SetRowTimer(SetTimerButton.Unavailable, "Démarrer le chrono, série 3"))
        StateCaption("À faire — Démarrer")
        SetRow("3", "—", "1:00", "0", SetRowState.Todo, "Valider la série 3", {}, timer = SetRowTimer(SetTimerButton.Start, "Démarrer le chrono, série 3"))
        StateCaption("En saisie (durée)")
        SetRow("3", "—", "0:90", "0", SetRowState.Todo, "Valider la série 3", {}, editingField = SetField.Weight, timer = SetRowTimer(SetTimerButton.Start, "Démarrer le chrono, série 3"), showDivider = false)
    }
}

@StudioComponentPreviews
@Composable
private fun RestBannerPreview() = StudioComponentPreview { RestBannerSamples() }

@StudioComponentPreviews
@Composable
private fun EmptyStatePreview() = StudioComponentPreview { EmptyStateSample() }

@StudioComponentPreviews
@Composable
private fun BottomSheetPreview() = StudioComponentPreview { BottomSheetSample() }

@StudioComponentPreviews
@Composable
private fun NumericKeypadPreview() = StudioComponentPreview { KeypadSample() }

@StudioComponentPreviews
@Composable
private fun NavigationPreview() = StudioComponentPreview { MiniBarAndNavSample() }

/** Hors maquette (séance en cours, § 15.7) : série validée en saisie sur les reps, « Préc. » à toucher. */
/** Hors planche : bouton icône plein (🔄 D42, boutons + du groupe « Aujourd'hui »), normal, pressé, inactif. */
@StudioComponentPreviews
@Composable
private fun IconButtonFilledPreview() = StudioComponentPreview {
    Row(horizontalArrangement = Arrangement.spacedBy(Studio.spacing.m)) {
        StudioIconButton(R.drawable.ds_ic_add, "Ajouter", {}, filled = true)
        StudioIconButton(R.drawable.ds_ic_add, "Ajouter", {}, filled = true, interactionSource = AlwaysPressedInteractionSource())
        StudioIconButton(R.drawable.ds_ic_add, "Ajouter", {}, filled = true, enabled = false)
    }
}

@StudioComponentPreviews
@Composable
private fun SetRowEditingDonePreview() = StudioComponentPreview {
    StateCaption("Validée, en saisie (reps)")
    SetRow("2", "80 × 8", "82,5", "9", SetRowState.Done, "Série 2 validée", {}, editingField = SetField.Reps, onPreviousClick = {})
    StateCaption("À faire, en saisie (charge), sans « Préc. »")
    SetRow("5", "—", "82,", "8", SetRowState.Todo, "Valider la série 5", {}, editingField = SetField.Weight, showDivider = false)
}

/** Hors maquette : en-tête du pavé avec « Supprimer la série » (séance en cours, § 15.7.4). */
@StudioComponentPreviews
@Composable
private fun KeypadHeaderDeletePreview() = StudioComponentPreview {
    KeypadPanel(shape = Studio.shapes.surface) {
        KeypadHeader(listOf("Kg · série 3", "Reps"), selectedIndex = 1, onSelect = {}, onHide = {}, onDelete = {}, deleteDescription = "Supprimer la série")
    }
    KeypadPanel(shape = Studio.shapes.surface) {
        KeypadHeader(listOf("Min · série 1", "Km", "Km/h", "%"), selectedIndex = 2, onSelect = {}, onHide = {}, onDelete = {}, deleteDescription = "Supprimer la série")
    }
}

/** 🔄 D47 (SPEC § 15.21.1) : puce « Chauffe » de l'en-tête du pavé, sélectionnée puis non. */
@StudioComponentPreviews
@Composable
private fun KeypadHeaderTogglePreview() = StudioComponentPreview {
    KeypadPanel(shape = Studio.shapes.surface) {
        KeypadHeader(
            listOf("Kg · chauffe 1", "Reps"), selectedIndex = 0, onSelect = {}, onHide = {}, onDelete = {}, deleteDescription = "Supprimer la série",
            toggle = KeypadToggle("Chauffe", checked = true, description = "Série de chauffe", onToggle = {}),
        )
    }
    KeypadPanel(shape = Studio.shapes.surface) {
        KeypadHeader(
            listOf("Kg · série 2", "Reps"), selectedIndex = 1, onSelect = {}, onHide = {}, onDelete = {}, deleteDescription = "Supprimer la série",
            toggle = KeypadToggle("Chauffe", checked = false, description = "Série de chauffe", onToggle = {}),
        )
    }
}

/**
 * 🔄 D46 (SPEC § 15.20.2) : lien de supersérie entre deux blocs, sous « + Série » ; le trait traverse
 * l'écart de 24 de la liste jusqu'au titre du bloc suivant. Série de chauffe : « C » dans la colonne « # ».
 */
@StudioComponentPreviews
@Composable
private fun SupersetLinkPreview() = StudioComponentPreview {
    Column {
        SetTableHeader("#", "Préc.", "Kg", "Reps")
        SetRow("C", "40 × 10", "40", "10", SetRowState.Done, "Chauffe 1 validée", {})
        SetRow("1", "80 × 8", "82,5", "8", SetRowState.Done, "Série 1 validée", {})
        SetRow("2", "80 × 8", "82,5", "8", SetRowState.Todo, "Valider la série 2", {}, showDivider = false)
        AddSetRow("Série", {})
        SupersetLink("Supersérie", "Supersérie : Développé couché, puis Tractions", extendBelow = Studio.spacing.l)
        Spacer(Modifier.height(Studio.spacing.l))
        ExerciseBlockHeader("Tractions", onOpenDetails = {}, onMore = {})
    }
}

/**
 * 🔄 D48 : glisser pour supprimer une série (SPEC § 15.22). Au repos, la ligne cache le fond ; ouverte
 * (seuil dépassé, confirmation affichée), le fond `downDim` et la poubelle `down` occupent la ligne.
 */
@StudioComponentPreviews
@Composable
private fun SwipeToDeletePreview() = StudioComponentPreview {
    StateCaption("Au repos")
    SwipeToDelete(deleting = false, onDelete = {}) {
        SetRow("1", "80 × 8", "82,5", "8", SetRowState.Done, "Série 1 validée", {})
    }
    StateCaption("Ouverte, confirmation affichée")
    SwipeToDelete(deleting = true, onDelete = {}) {
        SetRow("2", "80 × 8", "82,5", "8", SetRowState.Todo, "Valider la série 2", {})
    }
}

/** Hors maquette : champ texte (note d'un exercice), vide puis rempli. */
@StudioComponentPreviews
@Composable
private fun TextFieldPreview() = StudioComponentPreview {
    StateCaption("Vide")
    StudioTextField("", {}, placeholder = "Ajouter une note…")
    StateCaption("Rempli")
    StudioTextField("Prise un peu plus serrée, coudes à 45°", {}, placeholder = "Ajouter une note…")
}

/** Prochaine séance sans type suggéré (pas de puce), et avec des noms perso qui passent à la ligne. */
@StudioComponentPreviews
@Composable
private fun NextSessionCardVariantsPreview() = StudioComponentPreview {
    StateCaption("Sans suggestion")
    NextSessionCard(
        caption = "Prochaine séance",
        title = "Nouvelle séance",
        detail = "Choisis ta séance à l'étape suivante",
        types = emptyList(),
        selectedType = -1,
        onSelectType = {},
        actionLabel = "Démarrer",
        onAction = {},
    )
    StateCaption("Noms perso longs")
    NextSessionCard(
        caption = "Prochaine séance",
        title = "Épaules / Mollets",
        detail = "Dernière fois hier · 7 exercices",
        types = listOf("Épaules / Mollets", "Dos / Biceps lourd", "Pecs / Triceps", "Autre…"),
        selectedType = 0,
        onSelectType = {},
        actionLabel = "Démarrer",
        onAction = {},
    )
}

/** Mini-barre pendant un repos, puis hors repos (le chrono de la séance). */
@StudioComponentPreviews
@Composable
private fun MiniSessionBarStatesPreview() = StudioComponentPreview {
    StateCaption("Repos en cours")
    MiniSessionBar("Push", "repos", "1:48", "Reprendre", {})
    StateCaption("Hors repos")
    MiniSessionBar("Push", null, "17:48", "Reprendre", {})
}

/** Champ numérique sur une ligne (« Modifier la date »). */
@StudioComponentPreviews
@Composable
private fun TextFieldNumericPreview() = StudioComponentPreview {
    StateCaption("Numérique, une ligne")
    StudioTextField(
        "12",
        {},
        placeholder = "JJ",
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
    )
}
