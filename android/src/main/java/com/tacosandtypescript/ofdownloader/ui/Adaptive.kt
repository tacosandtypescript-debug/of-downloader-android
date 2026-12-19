package com.tacosandtypescript.ofdownloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * Distribución según el ancho disponible en dp, no según la orientación:
 * a partir de 600 dp (horizontal en casi cualquier teléfono, o tablet) se usan dos paneles.
 */
@Composable
fun isWideLayout(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/**
 * Dos paneles con desplazamiento independiente. El panel izquierdo lleva la cabecera y los resúmenes;
 * el derecho, la lista de trabajo. Ambos conservan su posición de scroll al girar el teléfono.
 */
@Composable
fun TwoPane(
    modifier: Modifier = Modifier,
    leftWeight: Float = 0.4f,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    Row(modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(
            Modifier.weight(leftWeight).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = left,
        )
        Column(
            Modifier.weight(1f - leftWeight).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = right,
        )
    }
}
