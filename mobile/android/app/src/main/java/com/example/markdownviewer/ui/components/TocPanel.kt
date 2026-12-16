package com.example.markdownviewer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.markdownviewer.R
import com.example.markdownviewer.model.TocItem

@Composable
fun TocPanel(
  items: List<TocItem>,
  onSelect: (TocItem) -> Unit,
  modifier: Modifier = Modifier,
  currentId: String = "",
) {
  var collapsed by remember(items) { mutableStateOf(emptySet<String>()) }
  val visible = remember(items, collapsed) {
    var hiddenBelow = 7
    items.filter { item ->
      if (item.level > hiddenBelow) false else {
        hiddenBelow = if (item.id in collapsed) item.level else 7
        true
      }
    }
  }
  Surface(modifier = modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
        Text(
          text = stringResource(R.string.toc_page_title),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      HorizontalDivider()
      if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
          Text(stringResource(R.string.toc_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      } else {
        LazyColumn(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
          items(visible, key = { it.id }) { item ->
            val index = items.indexOf(item)
            val hasChildren = items.getOrNull(index + 1)?.let { it.level > item.level } == true
            Surface(color = if (item.id == currentId) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = item.text,
              modifier =
                Modifier.weight(1f)
                  .clickable { onSelect(item) }
                  .padding(start = (12 + (item.level - 1) * 12).dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hasChildren) IconButton(onClick = { collapsed = if (item.id in collapsed) collapsed - item.id else collapsed + item.id }) {
              Icon(if (item.id in collapsed) Icons.Outlined.ChevronRight else Icons.Outlined.ExpandMore,
                contentDescription = stringResource(if (item.id in collapsed) R.string.reader_expand_heading else R.string.reader_collapse_heading, item.text))
            }
            }
            }
          }
        }
      }
    }
  }
}
