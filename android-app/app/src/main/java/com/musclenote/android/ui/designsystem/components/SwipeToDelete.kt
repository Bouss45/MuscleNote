package com.musclenote.android.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.musclenote.android.R
import com.musclenote.android.ui.designsystem.theme.Studio

/** Part de la largeur à dépasser pour demander la suppression (SPEC § 15.22.1). */
private const val DELETE_THRESHOLD = 0.4f

/**
 * Glisser pour supprimer — `SwipeToDelete` (DESIGN.md § 9.2, SPEC § 15.22, 🔄 D48) : [content] glisse
 * vers la gauche seulement et découvre un fond `downDim` avec la poubelle (`delete`, `down`) dans une
 * colonne de 48 à droite. Relâché avant 40 % de la largeur (et sans geste rapide), il revient ; après,
 * il glisse jusqu'au bout et appelle [onDelete], qui ouvre la confirmation de l'écran. Il reste ouvert
 * tant que [deleting] est vrai, et revient en place quand l'écran le repasse à faux (Annuler). Le
 * contenu est posé sur `background` pour cacher le rouge au repos ; fond et icône sont décoratifs
 * (l'action TalkBack est portée par le contenu).
 */
@Composable
fun SwipeToDelete(
    deleting: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(
        initialValue = if (deleting) SwipeToDismissBoxValue.EndToStart else SwipeToDismissBoxValue.Settled,
        positionalThreshold = { width -> width * DELETE_THRESHOLD },
    )
    LaunchedEffect(deleting) { if (!deleting) state.reset() }
    SwipeToDismissBox(
        state = state,
        // La ligne qui glisse ne déborde pas dans la marge de l'écran.
        modifier = modifier.clipToBounds(),
        enableDismissFromStartToEnd = false,
        onDismiss = { onDelete() },
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().background(Studio.colors.downDim),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(Studio.spacing.touch), contentAlignment = Alignment.Center) {
                    StudioIcon(R.drawable.ds_ic_delete, contentDescription = null, tint = Studio.colors.down)
                }
            }
        },
    ) {
        Box(Modifier.background(Studio.colors.background)) { content() }
    }
}
