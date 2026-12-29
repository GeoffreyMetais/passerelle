package fr.passerelle.client.feature.files.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.editor_markdown_empty
import fr.passerelle.client.core.designsystem.theme.Spacing
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MarkdownPreview(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val scrollState = rememberScrollState()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        if (blocks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.editor_markdown_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Surface
        }

        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                blocks.forEach { block ->
                    MarkdownBlockView(block = block)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(
    language: String?,
    code: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(Spacing.sm)) {
            if (!language.isNullOrBlank()) {
                Text(
                    text = language,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing.xs),
                )
            }
            Text(
                text = code,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock) {
    val colorScheme = MaterialTheme.colorScheme
    when (block) {
        is MarkdownBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmall
                2 -> MaterialTheme.typography.titleLarge
                3 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = rememberInlineText(block.inlines, colorScheme.primary, colorScheme.surfaceContainerHigh),
                    style = style,
                    color = colorScheme.onSurface,
                )
                if (block.level <= 2) {
                    HorizontalDivider(color = colorScheme.outlineVariant)
                }
            }
        }

        is MarkdownBlock.Paragraph -> {
            Text(
                text = rememberInlineText(block.inlines, colorScheme.primary, colorScheme.surfaceContainerHigh),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface,
            )
        }

        is MarkdownBlock.CodeBlock -> {
            CodeBlockView(language = block.language, code = block.code)
        }

        is MarkdownBlock.MermaidDiagram -> {
            val isDark = colorScheme.surface.luminance() < 0.5f
            MermaidDiagramView(
                source = block.source,
                isDarkTheme = isDark,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CodeBlockView(language = "mermaid", code = block.source)
            }
        }

        is MarkdownBlock.BlockQuote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(
                        color = colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.extraSmall,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(colorScheme.primary),
                )
                Text(
                    text = rememberInlineText(block.inlines, colorScheme.primary, colorScheme.surfaceContainerHigh),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }
        }

        is MarkdownBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                block.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                        Text(
                            text = rememberInlineText(item, colorScheme.primary, colorScheme.surfaceContainerHigh),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MarkdownBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                block.items.forEach { (number, item) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = "$number.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                        Text(
                            text = rememberInlineText(item, colorScheme.primary, colorScheme.surfaceContainerHigh),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MarkdownBlock.TaskList -> {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                block.items.forEach { (checked, item) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Icon(
                            imageVector = if (checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (checked) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = rememberInlineText(item, colorScheme.primary, colorScheme.surfaceContainerHigh),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (checked) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MarkdownBlock.Table -> {
            Surface(
                color = colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .background(colorScheme.surfaceContainer)
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        block.headers.forEach { cell ->
                            Text(
                                text = rememberInlineText(cell, colorScheme.primary, colorScheme.surfaceContainerHigh),
                                style = MaterialTheme.typography.labelLarge,
                                color = colorScheme.onSurface,
                                modifier = Modifier.widthIn(min = 96.dp, max = 260.dp),
                            )
                        }
                    }
                    block.rows.forEach { row ->
                        HorizontalDivider(color = colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            row.forEach { cell ->
                                Text(
                                    text = rememberInlineText(cell, colorScheme.primary, colorScheme.surfaceContainerHigh),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.widthIn(min = 96.dp, max = 260.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        MarkdownBlock.ThematicBreak -> {
            Spacer(Modifier.height(Spacing.xs))
            HorizontalDivider(color = colorScheme.outlineVariant)
            Spacer(Modifier.height(Spacing.xs))
        }
    }
}

@Composable
private fun rememberInlineText(
    inlines: List<MarkdownInline>,
    linkColor: Color,
    codeBackground: Color,
): AnnotatedString = remember(inlines, linkColor, codeBackground) {
    buildAnnotatedString {
        inlines.forEach { node ->
            when (node) {
                is MarkdownInline.Text -> append(node.text)
                is MarkdownInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(node.text)
                }
                is MarkdownInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(node.text)
                }
                is MarkdownInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(node.text)
                }
                is MarkdownInline.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                    )
                ) {
                    append(" ${node.text} ")
                }
                is MarkdownInline.Link -> withLink(
                    LinkAnnotation.Url(
                        url = node.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            )
                        ),
                    )
                ) {
                    append(node.label)
                }
            }
        }
    }
}
