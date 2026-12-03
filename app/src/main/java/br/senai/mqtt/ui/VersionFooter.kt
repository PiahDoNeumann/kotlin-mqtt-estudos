package br.senai.mqtt.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.senai.mqtt.BuildConfig
import br.senai.mqtt.R

/** Rodapé das telas: a versão instalada, a mesma comparada no aviso de atualização. */
@Composable
fun VersionFooter() {
    Text(
        stringResource(R.string.version_footer, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
    )
}
