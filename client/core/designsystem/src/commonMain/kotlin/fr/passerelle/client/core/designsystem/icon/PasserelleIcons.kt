package fr.passerelle.client.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom Material Filled vector icons used across Passerelle that are not included in
 * `material-icons-core`, avoiding the full `material-icons-extended` dependency.
 */
object PasserelleIcons {

    private var _archive: ImageVector? = null

    val Archive: ImageVector
        get() {
            _archive?.let { return it }
            val icon = ImageVector.Builder(
                name = "Archive",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.54f, 5.23f)
                    lineToRelative(-1.39f, -1.68f)
                    curveTo(18.88f, 3.21f, 18.47f, 3.0f, 18.0f, 3.0f)
                    horizontalLineTo(6.0f)
                    curveToRelative(-0.47f, 0.0f, -0.88f, 0.21f, -1.16f, 0.55f)
                    lineTo(3.46f, 5.23f)
                    curveTo(3.17f, 5.57f, 3.0f, 6.02f, 3.0f, 6.5f)
                    verticalLineTo(19.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(6.5f)
                    curveToRelative(0.0f, -0.48f, -0.17f, -0.93f, -0.46f, -1.27f)
                    close()
                    moveTo(12.0f, 17.5f)
                    lineTo(6.5f, 12.0f)
                    horizontalLineTo(10.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(3.5f)
                    lineTo(12.0f, 17.5f)
                    close()
                    moveTo(5.12f, 5.0f)
                    lineToRelative(0.81f, -1.0f)
                    horizontalLineToRelative(12.0f)
                    lineToRelative(0.94f, 1.0f)
                    horizontalLineTo(5.12f)
                    close()
                }
            }.build()
            _archive = icon
            return icon
        }

    private var _arrowDownward: ImageVector? = null

    val ArrowDownward: ImageVector
        get() {
            _arrowDownward?.let { return it }
            val icon = ImageVector.Builder(
                name = "ArrowDownward",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.0f, 12.0f)
                    lineToRelative(-1.41f, -1.41f)
                    lineTo(13.0f, 16.17f)
                    verticalLineTo(4.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(12.17f)
                    lineToRelative(-5.58f, -5.59f)
                    lineTo(4.0f, 12.0f)
                    lineToRelative(8.0f, 8.0f)
                    lineToRelative(8.0f, -8.0f)
                    close()
                }
            }.build()
            _arrowDownward = icon
            return icon
        }

    private var _arrowUpward: ImageVector? = null

    val ArrowUpward: ImageVector
        get() {
            _arrowUpward?.let { return it }
            val icon = ImageVector.Builder(
                name = "ArrowUpward",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(4.0f, 12.0f)
                    lineToRelative(1.41f, 1.41f)
                    lineTo(11.0f, 7.83f)
                    verticalLineTo(20.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(7.83f)
                    lineToRelative(5.58f, 5.59f)
                    lineTo(20.0f, 12.0f)
                    lineToRelative(-8.0f, -8.0f)
                    lineToRelative(-8.0f, 8.0f)
                    close()
                }
            }.build()
            _arrowUpward = icon
            return icon
        }

    private var _audioFile: ImageVector? = null

    val AudioFile: ImageVector
        get() {
            _audioFile?.let { return it }
            val icon = ImageVector.Builder(
                name = "AudioFile",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(14.0f, 2.0f)
                    horizontalLineTo(6.0f)
                    curveTo(4.9f, 2.0f, 4.01f, 2.9f, 4.01f, 4.0f)
                    lineTo(4.0f, 20.0f)
                    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
                    horizontalLineTo(18.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    lineTo(14.0f, 2.0f)
                    close()
                    moveTo(16.0f, 13.0f)
                    horizontalLineToRelative(-3.0f)
                    verticalLineToRelative(3.75f)
                    curveToRelative(0.0f, 1.24f, -1.01f, 2.25f, -2.25f, 2.25f)
                    reflectiveCurveTo(8.5f, 17.99f, 8.5f, 16.75f)
                    curveToRelative(0.0f, -1.24f, 1.01f, -2.25f, 2.25f, -2.25f)
                    curveToRelative(0.46f, 0.0f, 0.89f, 0.14f, 1.25f, 0.38f)
                    verticalLineTo(11.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineTo(13.0f)
                    close()
                    moveTo(13.0f, 9.0f)
                    verticalLineTo(3.5f)
                    lineTo(18.5f, 9.0f)
                    horizontalLineTo(13.0f)
                    close()
                }
            }.build()
            _audioFile = icon
            return icon
        }

    private var _checkBox: ImageVector? = null

    val CheckBox: ImageVector
        get() {
            _checkBox?.let { return it }
            val icon = ImageVector.Builder(
                name = "CheckBox",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(19.0f, 3.0f)
                    horizontalLineTo(5.0f)
                    curveToRelative(-1.11f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    curveToRelative(1.11f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(5.0f)
                    curveToRelative(0.0f, -1.1f, -0.89f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(10.0f, 17.0f)
                    lineToRelative(-5.0f, -5.0f)
                    lineToRelative(1.41f, -1.41f)
                    lineTo(10.0f, 14.17f)
                    lineToRelative(7.59f, -7.59f)
                    lineTo(19.0f, 8.0f)
                    lineToRelative(-9.0f, 9.0f)
                    close()
                }
            }.build()
            _checkBox = icon
            return icon
        }

    private var _checkBoxOutlineBlank: ImageVector? = null

    val CheckBoxOutlineBlank: ImageVector
        get() {
            _checkBoxOutlineBlank?.let { return it }
            val icon = ImageVector.Builder(
                name = "CheckBoxOutlineBlank",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(19.0f, 5.0f)
                    verticalLineToRelative(14.0f)
                    horizontalLineTo(5.0f)
                    verticalLineTo(5.0f)
                    horizontalLineToRelative(14.0f)
                    moveToRelative(0.0f, -2.0f)
                    horizontalLineTo(5.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(5.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                }
            }.build()
            _checkBoxOutlineBlank = icon
            return icon
        }

    private var _chevronRight: ImageVector? = null

    val ChevronRight: ImageVector
        get() {
            _chevronRight?.let { return it }
            val icon = ImageVector.Builder(
                name = "ChevronRight",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(10.0f, 6.0f)
                    lineTo(8.59f, 7.41f)
                    lineTo(13.17f, 12.0f)
                    lineToRelative(-4.58f, 4.59f)
                    lineTo(10.0f, 18.0f)
                    lineToRelative(6.0f, -6.0f)
                    close()
                }
            }.build()
            _chevronRight = icon
            return icon
        }

    private var _cloud: ImageVector? = null

    val Cloud: ImageVector
        get() {
            _cloud?.let { return it }
            val icon = ImageVector.Builder(
                name = "Cloud",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(19.35f, 10.04f)
                    curveTo(18.67f, 6.59f, 15.64f, 4.0f, 12.0f, 4.0f)
                    curveTo(9.11f, 4.0f, 6.6f, 5.64f, 5.35f, 8.04f)
                    curveTo(2.34f, 8.36f, 0.0f, 10.91f, 0.0f, 14.0f)
                    curveToRelative(0.0f, 3.31f, 2.69f, 6.0f, 6.0f, 6.0f)
                    horizontalLineToRelative(13.0f)
                    curveToRelative(2.76f, 0.0f, 5.0f, -2.24f, 5.0f, -5.0f)
                    curveToRelative(0.0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f)
                    close()
                }
            }.build()
            _cloud = icon
            return icon
        }

    private var _contentCopy: ImageVector? = null

    val ContentCopy: ImageVector
        get() {
            _contentCopy?.let { return it }
            val icon = ImageVector.Builder(
                name = "ContentCopy",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(16.0f, 1.0f)
                    lineTo(4.0f, 1.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    horizontalLineToRelative(2.0f)
                    lineTo(4.0f, 3.0f)
                    horizontalLineToRelative(12.0f)
                    lineTo(16.0f, 1.0f)
                    close()
                    moveTo(19.0f, 5.0f)
                    lineTo(8.0f, 5.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(11.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    lineTo(21.0f, 7.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(19.0f, 21.0f)
                    lineTo(8.0f, 21.0f)
                    lineTo(8.0f, 7.0f)
                    horizontalLineToRelative(11.0f)
                    verticalLineToRelative(14.0f)
                    close()
                }
            }.build()
            _contentCopy = icon
            return icon
        }

    private var _createNewFolder: ImageVector? = null

    val CreateNewFolder: ImageVector
        get() {
            _createNewFolder?.let { return it }
            val icon = ImageVector.Builder(
                name = "CreateNewFolder",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.0f, 6.0f)
                    horizontalLineToRelative(-8.0f)
                    lineToRelative(-2.0f, -2.0f)
                    horizontalLineTo(4.0f)
                    curveToRelative(-1.11f, 0.0f, -1.99f, 0.89f, -1.99f, 2.0f)
                    lineTo(2.0f, 18.0f)
                    curveToRelative(0.0f, 1.11f, 0.89f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(16.0f)
                    curveToRelative(1.11f, 0.0f, 2.0f, -0.89f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    curveToRelative(0.0f, -1.11f, -0.89f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(19.0f, 14.0f)
                    horizontalLineToRelative(-3.0f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineToRelative(-3.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineTo(9.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(2.0f)
                    close()
                }
            }.build()
            _createNewFolder = icon
            return icon
        }

    private var _upload: ImageVector? = null

    val Upload: ImageVector
        get() {
            _upload?.let { return it }
            val icon = ImageVector.Builder(
                name = "Upload",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(5.0f, 20.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(5.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(5.0f, 10.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(6.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineToRelative(-6.0f)
                    horizontalLineToRelative(4.0f)
                    lineToRelative(-7.0f, -7.0f)
                    lineToRelative(-7.0f, 7.0f)
                    close()
                }
            }.build()
            _upload = icon
            return icon
        }

    private var _darkMode: ImageVector? = null

    val DarkMode: ImageVector
        get() {
            _darkMode?.let { return it }
            val icon = ImageVector.Builder(
                name = "DarkMode",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 3.0f)
                    curveToRelative(-4.97f, 0.0f, -9.0f, 4.03f, -9.0f, 9.0f)
                    reflectiveCurveToRelative(4.03f, 9.0f, 9.0f, 9.0f)
                    reflectiveCurveToRelative(9.0f, -4.03f, 9.0f, -9.0f)
                    curveToRelative(0.0f, -0.46f, -0.04f, -0.92f, -0.1f, -1.36f)
                    curveToRelative(-0.98f, 1.37f, -2.58f, 2.26f, -4.4f, 2.26f)
                    curveToRelative(-2.98f, 0.0f, -5.4f, -2.42f, -5.4f, -5.4f)
                    curveToRelative(0.0f, -1.81f, 0.89f, -3.42f, 2.26f, -4.4f)
                    curveTo(12.92f, 3.04f, 12.46f, 3.0f, 12.0f, 3.0f)
                    lineTo(12.0f, 3.0f)
                    close()
                }
            }.build()
            _darkMode = icon
            return icon
        }

    private var _delete: ImageVector? = null

    val Delete: ImageVector
        get() {
            _delete?.let { return it }
            val icon = ImageVector.Builder(
                name = "Delete",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(6.0f, 19.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(8.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(7.0f)
                    horizontalLineTo(6.0f)
                    verticalLineToRelative(12.0f)
                    close()
                    moveTo(19.0f, 4.0f)
                    horizontalLineToRelative(-3.5f)
                    lineToRelative(-1.0f, -1.0f)
                    horizontalLineToRelative(-5.0f)
                    lineToRelative(-1.0f, 1.0f)
                    horizontalLineTo(5.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineTo(4.0f)
                    close()
                }
            }.build()
            _delete = icon
            return icon
        }

    private var _download: ImageVector? = null

    val Download: ImageVector
        get() {
            _download?.let { return it }
            val icon = ImageVector.Builder(
                name = "Download",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(5.0f, 20.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(5.0f)
                    verticalLineTo(20.0f)
                    close()
                    moveTo(19.0f, 9.0f)
                    horizontalLineToRelative(-4.0f)
                    verticalLineTo(3.0f)
                    horizontalLineTo(9.0f)
                    verticalLineToRelative(6.0f)
                    horizontalLineTo(5.0f)
                    lineToRelative(7.0f, 7.0f)
                    lineTo(19.0f, 9.0f)
                    close()
                }
            }.build()
            _download = icon
            return icon
        }

    private var _driveFileMove: ImageVector? = null

    val DriveFileMove: ImageVector
        get() {
            _driveFileMove?.let { return it }
            val icon = ImageVector.Builder(
                name = "DriveFileMove",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = true,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.0f, 6.0f)
                    horizontalLineToRelative(-8.0f)
                    lineToRelative(-2.0f, -2.0f)
                    horizontalLineTo(4.0f)
                    curveTo(2.9f, 4.0f, 2.0f, 4.9f, 2.0f, 6.0f)
                    verticalLineToRelative(12.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(16.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    curveTo(22.0f, 6.9f, 21.1f, 6.0f, 20.0f, 6.0f)
                    close()
                    moveTo(14.0f, 18.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineToRelative(-4.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineTo(8.0f)
                    lineToRelative(5.0f, 5.0f)
                    lineTo(14.0f, 18.0f)
                    close()
                }
            }.build()
            _driveFileMove = icon
            return icon
        }

    private var _edit: ImageVector? = null

    val Edit: ImageVector
        get() {
            _edit?.let { return it }
            val icon = ImageVector.Builder(
                name = "Edit",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(3.0f, 17.25f)
                    verticalLineTo(21.0f)
                    horizontalLineToRelative(3.75f)
                    lineTo(17.81f, 9.94f)
                    lineToRelative(-3.75f, -3.75f)
                    lineTo(3.0f, 17.25f)
                    close()
                    moveTo(20.71f, 7.04f)
                    curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0.0f, -1.41f)
                    lineToRelative(-2.34f, -2.34f)
                    curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
                    lineToRelative(-1.83f, 1.83f)
                    lineToRelative(3.75f, 3.75f)
                    lineToRelative(1.83f, -1.83f)
                    close()
                }
            }.build()
            _edit = icon
            return icon
        }

    private var _event: ImageVector? = null

    val Event: ImageVector
        get() {
            _event?.let { return it }
            val icon = ImageVector.Builder(
                name = "Event",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(17.0f, 12.0f)
                    horizontalLineToRelative(-5.0f)
                    verticalLineToRelative(5.0f)
                    horizontalLineToRelative(5.0f)
                    verticalLineToRelative(-5.0f)
                    close()
                    moveTo(16.0f, 1.0f)
                    verticalLineToRelative(2.0f)
                    lineTo(8.0f, 3.0f)
                    lineTo(8.0f, 1.0f)
                    lineTo(6.0f, 1.0f)
                    verticalLineToRelative(2.0f)
                    lineTo(5.0f, 3.0f)
                    curveToRelative(-1.11f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
                    lineTo(3.0f, 19.0f)
                    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    lineTo(21.0f, 5.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    horizontalLineToRelative(-1.0f)
                    lineTo(18.0f, 1.0f)
                    horizontalLineToRelative(-2.0f)
                    close()
                    moveTo(19.0f, 19.0f)
                    lineTo(5.0f, 19.0f)
                    lineTo(5.0f, 8.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(11.0f)
                    close()
                }
            }.build()
            _event = icon
            return icon
        }

    private var _folder: ImageVector? = null

    val Folder: ImageVector
        get() {
            _folder?.let { return it }
            val icon = ImageVector.Builder(
                name = "Folder",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(10.0f, 4.0f)
                    horizontalLineTo(4.0f)
                    curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
                    lineTo(2.0f, 18.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(16.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    horizontalLineToRelative(-8.0f)
                    lineToRelative(-2.0f, -2.0f)
                    close()
                }
            }.build()
            _folder = icon
            return icon
        }

    private var _folderZip: ImageVector? = null

    val FolderZip: ImageVector
        get() {
            _folderZip?.let { return it }
            val icon = ImageVector.Builder(
                name = "FolderZip",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.0f, 6.0f)
                    horizontalLineToRelative(-8.0f)
                    lineToRelative(-2.0f, -2.0f)
                    horizontalLineTo(4.0f)
                    curveTo(2.9f, 4.0f, 2.01f, 4.9f, 2.01f, 6.0f)
                    lineTo(2.0f, 18.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(16.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    curveTo(22.0f, 6.9f, 21.1f, 6.0f, 20.0f, 6.0f)
                    close()
                    moveTo(18.0f, 12.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineTo(8.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(12.0f)
                    close()
                }
            }.build()
            _folderZip = icon
            return icon
        }

    private var _gridView: ImageVector? = null

    val GridView: ImageVector
        get() {
            _gridView?.let { return it }
            val icon = ImageVector.Builder(
                name = "GridView",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(
                    fill = SolidColor(Color.Black),
                    pathFillType = PathFillType.EvenOdd,
                ) {
                    moveTo(3.0f, 3.0f)
                    verticalLineToRelative(8.0f)
                    horizontalLineToRelative(8.0f)
                    lineTo(11.0f, 3.0f)
                    lineTo(3.0f, 3.0f)
                    close()
                    moveTo(9.0f, 9.0f)
                    lineTo(5.0f, 9.0f)
                    lineTo(5.0f, 5.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(4.0f)
                    close()
                    moveTo(3.0f, 13.0f)
                    verticalLineToRelative(8.0f)
                    horizontalLineToRelative(8.0f)
                    verticalLineToRelative(-8.0f)
                    lineTo(3.0f, 13.0f)
                    close()
                    moveTo(9.0f, 19.0f)
                    lineTo(5.0f, 19.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(4.0f)
                    close()
                    moveTo(13.0f, 3.0f)
                    verticalLineToRelative(8.0f)
                    horizontalLineToRelative(8.0f)
                    lineTo(21.0f, 3.0f)
                    horizontalLineToRelative(-8.0f)
                    close()
                    moveTo(19.0f, 9.0f)
                    horizontalLineToRelative(-4.0f)
                    lineTo(15.0f, 5.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(4.0f)
                    close()
                    moveTo(13.0f, 13.0f)
                    verticalLineToRelative(8.0f)
                    horizontalLineToRelative(8.0f)
                    verticalLineToRelative(-8.0f)
                    horizontalLineToRelative(-8.0f)
                    close()
                    moveTo(19.0f, 19.0f)
                    horizontalLineToRelative(-4.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(4.0f)
                    close()
                }
            }.build()
            _gridView = icon
            return icon
        }

    private var _group: ImageVector? = null

    val Group: ImageVector
        get() {
            _group?.let { return it }
            val icon = ImageVector.Builder(
                name = "Group",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(16.0f, 11.0f)
                    curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
                    reflectiveCurveTo(17.66f, 5.0f, 16.0f, 5.0f)
                    curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
                    reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
                    close()
                    moveTo(8.0f, 11.0f)
                    curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
                    reflectiveCurveTo(9.66f, 5.0f, 8.0f, 5.0f)
                    curveTo(6.34f, 5.0f, 5.0f, 6.34f, 5.0f, 8.0f)
                    reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
                    close()
                    moveTo(8.0f, 13.0f)
                    curveToRelative(-2.33f, 0.0f, -7.0f, 1.17f, -7.0f, 3.5f)
                    verticalLineTo(19.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(-2.5f)
                    curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
                    close()
                    moveTo(16.0f, 13.0f)
                    curveToRelative(-0.29f, 0.0f, -0.62f, 0.02f, -0.97f, 0.05f)
                    curveToRelative(1.16f, 0.84f, 1.97f, 1.97f, 1.97f, 3.45f)
                    verticalLineTo(19.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineToRelative(-2.5f)
                    curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
                    close()
                }
            }.build()
            _group = icon
            return icon
        }

    private var _image: ImageVector? = null

    val Image: ImageVector
        get() {
            _image?.let { return it }
            val icon = ImageVector.Builder(
                name = "Image",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(21.0f, 19.0f)
                    verticalLineTo(5.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    horizontalLineTo(5.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    close()
                    moveTo(8.5f, 13.5f)
                    lineToRelative(2.5f, 3.01f)
                    lineTo(14.5f, 12.0f)
                    lineToRelative(4.5f, 6.0f)
                    horizontalLineTo(5.0f)
                    lineToRelative(3.5f, -4.5f)
                    close()
                }
            }.build()
            _image = icon
            return icon
        }

    private var _insertDriveFile: ImageVector? = null

    val InsertDriveFile: ImageVector
        get() {
            _insertDriveFile?.let { return it }
            val icon = ImageVector.Builder(
                name = "InsertDriveFile",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = true,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(6.0f, 2.0f)
                    curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
                    lineTo(4.0f, 20.0f)
                    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
                    lineTo(18.0f, 22.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    lineTo(20.0f, 8.0f)
                    lineToRelative(-6.0f, -6.0f)
                    lineTo(6.0f, 2.0f)
                    close()
                    moveTo(13.0f, 9.0f)
                    lineTo(13.0f, 3.5f)
                    lineTo(18.5f, 9.0f)
                    lineTo(13.0f, 9.0f)
                    close()
                }
            }.build()
            _insertDriveFile = icon
            return icon
        }

    private var _lightMode: ImageVector? = null

    val LightMode: ImageVector
        get() {
            _lightMode?.let { return it }
            val icon = ImageVector.Builder(
                name = "LightMode",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 7.0f)
                    curveToRelative(-2.76f, 0.0f, -5.0f, 2.24f, -5.0f, 5.0f)
                    reflectiveCurveToRelative(2.24f, 5.0f, 5.0f, 5.0f)
                    reflectiveCurveToRelative(5.0f, -2.24f, 5.0f, -5.0f)
                    reflectiveCurveTo(14.76f, 7.0f, 12.0f, 7.0f)
                    lineTo(12.0f, 7.0f)
                    close()
                    moveTo(2.0f, 13.0f)
                    lineToRelative(2.0f, 0.0f)
                    curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
                    reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
                    lineToRelative(-2.0f, 0.0f)
                    curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
                    reflectiveCurveTo(1.45f, 13.0f, 2.0f, 13.0f)
                    close()
                    moveTo(20.0f, 13.0f)
                    lineToRelative(2.0f, 0.0f)
                    curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
                    reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
                    lineToRelative(-2.0f, 0.0f)
                    curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
                    reflectiveCurveTo(19.45f, 13.0f, 20.0f, 13.0f)
                    close()
                    moveTo(11.0f, 2.0f)
                    verticalLineToRelative(2.0f)
                    curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
                    reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
                    verticalLineTo(2.0f)
                    curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
                    reflectiveCurveTo(11.0f, 1.45f, 11.0f, 2.0f)
                    close()
                    moveTo(11.0f, 20.0f)
                    verticalLineToRelative(2.0f)
                    curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
                    reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
                    verticalLineToRelative(-2.0f)
                    curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
                    curveTo(11.45f, 19.0f, 11.0f, 19.45f, 11.0f, 20.0f)
                    close()
                    moveTo(5.99f, 4.58f)
                    curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
                    curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
                    lineToRelative(1.06f, 1.06f)
                    curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0.0f)
                    reflectiveCurveToRelative(0.39f, -1.03f, 0.0f, -1.41f)
                    lineTo(5.99f, 4.58f)
                    close()
                    moveTo(18.36f, 16.95f)
                    curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
                    curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
                    lineToRelative(1.06f, 1.06f)
                    curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0.0f)
                    curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
                    lineTo(18.36f, 16.95f)
                    close()
                    moveTo(19.42f, 5.99f)
                    curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
                    curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
                    lineToRelative(-1.06f, 1.06f)
                    curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
                    reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0.0f)
                    lineTo(19.42f, 5.99f)
                    close()
                    moveTo(7.05f, 18.36f)
                    curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
                    curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
                    lineToRelative(-1.06f, 1.06f)
                    curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
                    reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0.0f)
                    lineTo(7.05f, 18.36f)
                    close()
                }
            }.build()
            _lightMode = icon
            return icon
        }

    private var _link: ImageVector? = null

    val Link: ImageVector
        get() {
            _link?.let { return it }
            val icon = ImageVector.Builder(
                name = "Link",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(3.9f, 12.0f)
                    curveToRelative(0.0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
                    horizontalLineToRelative(4.0f)
                    lineTo(11.0f, 7.0f)
                    lineTo(7.0f, 7.0f)
                    curveToRelative(-2.76f, 0.0f, -5.0f, 2.24f, -5.0f, 5.0f)
                    reflectiveCurveToRelative(2.24f, 5.0f, 5.0f, 5.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(-1.9f)
                    lineTo(7.0f, 15.1f)
                    curveToRelative(-1.71f, 0.0f, -3.1f, -1.39f, -3.1f, -3.1f)
                    close()
                    moveTo(8.0f, 13.0f)
                    horizontalLineToRelative(8.0f)
                    verticalLineToRelative(-2.0f)
                    lineTo(8.0f, 11.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(17.0f, 7.0f)
                    horizontalLineToRelative(-4.0f)
                    verticalLineToRelative(1.9f)
                    horizontalLineToRelative(4.0f)
                    curveToRelative(1.71f, 0.0f, 3.1f, 1.39f, 3.1f, 3.1f)
                    reflectiveCurveToRelative(-1.39f, 3.1f, -3.1f, 3.1f)
                    horizontalLineToRelative(-4.0f)
                    lineTo(13.0f, 17.0f)
                    horizontalLineToRelative(4.0f)
                    curveToRelative(2.76f, 0.0f, 5.0f, -2.24f, 5.0f, -5.0f)
                    reflectiveCurveToRelative(-2.24f, -5.0f, -5.0f, -5.0f)
                    close()
                }
            }.build()
            _link = icon
            return icon
        }

    private var _lock: ImageVector? = null

    val Lock: ImageVector
        get() {
            _lock?.let { return it }
            val icon = ImageVector.Builder(
                name = "Lock",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(18.0f, 8.0f)
                    horizontalLineToRelative(-1.0f)
                    verticalLineTo(6.0f)
                    curveToRelative(0.0f, -2.76f, -2.24f, -5.0f, -5.0f, -5.0f)
                    reflectiveCurveTo(7.0f, 3.24f, 7.0f, 6.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineTo(6.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(10.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(12.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(10.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(12.0f, 17.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, -0.9f, -2.0f, -2.0f)
                    reflectiveCurveToRelative(0.9f, -2.0f, 2.0f, -2.0f)
                    reflectiveCurveToRelative(2.0f, 0.9f, 2.0f, 2.0f)
                    reflectiveCurveToRelative(-0.9f, 2.0f, -2.0f, 2.0f)
                    close()
                    moveTo(15.1f, 8.0f)
                    horizontalLineTo(8.9f)
                    verticalLineTo(6.0f)
                    curveToRelative(0.0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
                    curveToRelative(1.71f, 0.0f, 3.1f, 1.39f, 3.1f, 3.1f)
                    verticalLineToRelative(2.0f)
                    close()
                }
            }.build()
            _lock = icon
            return icon
        }

    private var _lockOpen: ImageVector? = null

    val LockOpen: ImageVector
        get() {
            _lockOpen?.let { return it }
            val icon = ImageVector.Builder(
                name = "LockOpen",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 17.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                    reflectiveCurveToRelative(-2.0f, 0.9f, -2.0f, 2.0f)
                    reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                    close()
                    moveTo(18.0f, 8.0f)
                    horizontalLineToRelative(-1.0f)
                    verticalLineTo(6.0f)
                    curveToRelative(0.0f, -2.76f, -2.24f, -5.0f, -5.0f, -5.0f)
                    reflectiveCurveTo(7.0f, 3.24f, 7.0f, 6.0f)
                    horizontalLineToRelative(1.9f)
                    curveToRelative(0.0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
                    curveToRelative(1.71f, 0.0f, 3.1f, 1.39f, 3.1f, 3.1f)
                    verticalLineToRelative(2.0f)
                    horizontalLineTo(6.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(10.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(12.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(10.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(18.0f, 20.0f)
                    horizontalLineTo(6.0f)
                    verticalLineTo(10.0f)
                    horizontalLineToRelative(12.0f)
                    verticalLineToRelative(10.0f)
                    close()
                }
            }.build()
            _lockOpen = icon
            return icon
        }

    private var _logout: ImageVector? = null

    val Logout: ImageVector
        get() {
            _logout?.let { return it }
            val icon = ImageVector.Builder(
                name = "Logout",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = true,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(17.0f, 7.0f)
                    lineToRelative(-1.41f, 1.41f)
                    lineTo(18.17f, 11.0f)
                    horizontalLineTo(8.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(10.17f)
                    lineToRelative(-2.58f, 2.58f)
                    lineTo(17.0f, 17.0f)
                    lineToRelative(5.0f, -5.0f)
                    close()
                    moveTo(4.0f, 5.0f)
                    horizontalLineToRelative(8.0f)
                    verticalLineTo(3.0f)
                    horizontalLineTo(4.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(8.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(4.0f)
                    verticalLineTo(5.0f)
                    close()
                }
            }.build()
            _logout = icon
            return icon
        }

    private var _moreVert: ImageVector? = null

    val MoreVert: ImageVector
        get() {
            _moreVert?.let { return it }
            val icon = ImageVector.Builder(
                name = "MoreVert",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 8.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                    reflectiveCurveToRelative(-2.0f, 0.9f, -2.0f, 2.0f)
                    reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                    close()
                    moveTo(12.0f, 10.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                    reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
                    reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(12.0f, 16.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
                    reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
                    reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                }
            }.build()
            _moreVert = icon
            return icon
        }

    private var _pictureAsPdf: ImageVector? = null

    val PictureAsPdf: ImageVector
        get() {
            _pictureAsPdf?.let { return it }
            val icon = ImageVector.Builder(
                name = "PictureAsPdf",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(20.0f, 2.0f)
                    lineTo(8.0f, 2.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    verticalLineToRelative(12.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(12.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    lineTo(22.0f, 4.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(11.5f, 9.5f)
                    curveToRelative(0.0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
                    lineTo(9.0f, 11.0f)
                    verticalLineToRelative(2.0f)
                    lineTo(7.5f, 13.0f)
                    lineTo(7.5f, 7.0f)
                    lineTo(10.0f, 7.0f)
                    curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
                    verticalLineToRelative(1.0f)
                    close()
                    moveTo(16.5f, 11.5f)
                    curveToRelative(0.0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
                    horizontalLineToRelative(-2.5f)
                    lineTo(12.5f, 7.0f)
                    lineTo(15.0f, 7.0f)
                    curveToRelative(0.83f, 0.0f, 1.5f, 0.67f, 1.5f, 1.5f)
                    verticalLineToRelative(3.0f)
                    close()
                    moveTo(20.5f, 8.5f)
                    lineTo(19.0f, 8.5f)
                    verticalLineToRelative(1.0f)
                    horizontalLineToRelative(1.5f)
                    lineTo(20.5f, 11.0f)
                    lineTo(19.0f, 11.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(-1.5f)
                    lineTo(17.5f, 7.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(1.5f)
                    close()
                    moveTo(9.0f, 9.5f)
                    horizontalLineToRelative(1.0f)
                    verticalLineToRelative(-1.0f)
                    lineTo(9.0f, 8.5f)
                    verticalLineToRelative(1.0f)
                    close()
                    moveTo(4.0f, 6.0f)
                    lineTo(2.0f, 6.0f)
                    verticalLineToRelative(14.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(-2.0f)
                    lineTo(4.0f, 20.0f)
                    lineTo(4.0f, 6.0f)
                    close()
                    moveTo(14.0f, 11.5f)
                    horizontalLineToRelative(1.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineToRelative(-1.0f)
                    verticalLineToRelative(3.0f)
                    close()
                }
            }.build()
            _pictureAsPdf = icon
            return icon
        }

    private var _qrCode2: ImageVector? = null

    val QrCode2: ImageVector
        get() {
            _qrCode2?.let { return it }
            val icon = ImageVector.Builder(
                name = "QrCode2",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(15.0f, 21.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(21.0f)
                    close()
                    moveTo(13.0f, 14.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(5.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(14.0f)
                    close()
                    moveTo(21.0f, 12.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(4.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(12.0f)
                    close()
                    moveTo(19.0f, 10.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(10.0f)
                    close()
                    moveTo(7.0f, 12.0f)
                    horizontalLineTo(5.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(12.0f)
                    close()
                    moveTo(5.0f, 10.0f)
                    horizontalLineTo(3.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(10.0f)
                    close()
                    moveTo(12.0f, 5.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(3.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineTo(5.0f)
                    close()
                    moveTo(4.5f, 4.5f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineTo(4.5f)
                    close()
                    moveTo(9.0f, 9.0f)
                    horizontalLineTo(3.0f)
                    verticalLineTo(3.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineTo(9.0f)
                    close()
                    moveTo(4.5f, 16.5f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineTo(4.5f)
                    close()
                    moveTo(9.0f, 21.0f)
                    horizontalLineTo(3.0f)
                    verticalLineToRelative(-6.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineTo(21.0f)
                    close()
                    moveTo(16.5f, 4.5f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineTo(16.5f)
                    close()
                    moveTo(21.0f, 9.0f)
                    horizontalLineToRelative(-6.0f)
                    verticalLineTo(3.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineTo(9.0f)
                    close()
                    moveTo(19.0f, 19.0f)
                    verticalLineToRelative(-3.0f)
                    lineToRelative(-4.0f, 0.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(19.0f)
                    close()
                    moveTo(17.0f, 12.0f)
                    lineToRelative(-4.0f, 0.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineTo(12.0f)
                    close()
                    moveTo(13.0f, 10.0f)
                    horizontalLineTo(7.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(10.0f)
                    close()
                    moveTo(14.0f, 9.0f)
                    verticalLineTo(7.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineTo(5.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(4.0f)
                    lineTo(14.0f, 9.0f)
                    close()
                    moveTo(6.75f, 5.25f)
                    horizontalLineToRelative(-1.5f)
                    verticalLineToRelative(1.5f)
                    horizontalLineToRelative(1.5f)
                    verticalLineTo(5.25f)
                    close()
                    moveTo(6.75f, 17.25f)
                    horizontalLineToRelative(-1.5f)
                    verticalLineToRelative(1.5f)
                    horizontalLineToRelative(1.5f)
                    verticalLineTo(17.25f)
                    close()
                    moveTo(18.75f, 5.25f)
                    horizontalLineToRelative(-1.5f)
                    verticalLineToRelative(1.5f)
                    horizontalLineToRelative(1.5f)
                    verticalLineTo(5.25f)
                    close()
                }
            }.build()
            _qrCode2 = icon
            return icon
        }

    private var _selectAll: ImageVector? = null

    val SelectAll: ImageVector
        get() {
            _selectAll?.let { return it }
            val icon = ImageVector.Builder(
                name = "SelectAll",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(3.0f, 5.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(3.0f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                    close()
                    moveTo(3.0f, 13.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(3.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(7.0f, 21.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(7.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(3.0f, 9.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(7.0f)
                    horizontalLineTo(3.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(13.0f, 3.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(3.0f)
                    close()
                    moveTo(19.0f, 3.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                    close()
                    moveTo(5.0f, 21.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(3.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    close()
                    moveTo(3.0f, 17.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(3.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(9.0f, 3.0f)
                    horizontalLineTo(7.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(3.0f)
                    close()
                    moveTo(11.0f, 21.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(19.0f, 13.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(19.0f, 21.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(19.0f, 9.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(7.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(19.0f, 17.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(15.0f, 21.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(15.0f, 5.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineTo(3.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(7.0f, 17.0f)
                    horizontalLineToRelative(10.0f)
                    verticalLineTo(7.0f)
                    horizontalLineTo(7.0f)
                    verticalLineToRelative(10.0f)
                    close()
                    moveTo(9.0f, 9.0f)
                    horizontalLineToRelative(6.0f)
                    verticalLineToRelative(6.0f)
                    horizontalLineTo(9.0f)
                    verticalLineTo(9.0f)
                    close()
                }
            }.build()
            _selectAll = icon
            return icon
        }

    private var _settings: ImageVector? = null

    val Settings: ImageVector
        get() {
            _settings?.let { return it }
            val icon = ImageVector.Builder(
                name = "Settings",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(19.14f, 12.94f)
                    curveToRelative(0.04f, -0.3f, 0.06f, -0.61f, 0.06f, -0.94f)
                    curveToRelative(0.0f, -0.32f, -0.02f, -0.64f, -0.07f, -0.94f)
                    lineToRelative(2.03f, -1.58f)
                    curveToRelative(0.18f, -0.14f, 0.23f, -0.41f, 0.12f, -0.61f)
                    lineToRelative(-1.92f, -3.32f)
                    curveToRelative(-0.12f, -0.22f, -0.37f, -0.29f, -0.59f, -0.22f)
                    lineToRelative(-2.39f, 0.96f)
                    curveToRelative(-0.5f, -0.38f, -1.03f, -0.7f, -1.62f, -0.94f)
                    lineTo(14.4f, 2.81f)
                    curveToRelative(-0.04f, -0.24f, -0.24f, -0.41f, -0.48f, -0.41f)
                    horizontalLineToRelative(-3.84f)
                    curveToRelative(-0.24f, 0.0f, -0.43f, 0.17f, -0.47f, 0.41f)
                    lineTo(9.25f, 5.35f)
                    curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
                    lineTo(5.24f, 5.33f)
                    curveToRelative(-0.22f, -0.08f, -0.47f, 0.0f, -0.59f, 0.22f)
                    lineTo(2.74f, 8.87f)
                    curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
                    lineToRelative(2.03f, 1.58f)
                    curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12.0f)
                    reflectiveCurveToRelative(0.02f, 0.64f, 0.07f, 0.94f)
                    lineToRelative(-2.03f, 1.58f)
                    curveToRelative(-0.18f, 0.14f, -0.23f, 0.41f, -0.12f, 0.61f)
                    lineToRelative(1.92f, 3.32f)
                    curveToRelative(0.12f, 0.22f, 0.37f, 0.29f, 0.59f, 0.22f)
                    lineToRelative(2.39f, -0.96f)
                    curveToRelative(0.5f, 0.38f, 1.03f, 0.7f, 1.62f, 0.94f)
                    lineToRelative(0.36f, 2.54f)
                    curveToRelative(0.05f, 0.24f, 0.24f, 0.41f, 0.48f, 0.41f)
                    horizontalLineToRelative(3.84f)
                    curveToRelative(0.24f, 0.0f, 0.44f, -0.17f, 0.47f, -0.41f)
                    lineToRelative(0.36f, -2.54f)
                    curveToRelative(0.59f, -0.24f, 1.13f, -0.56f, 1.62f, -0.94f)
                    lineToRelative(2.39f, 0.96f)
                    curveToRelative(0.22f, 0.08f, 0.47f, 0.0f, 0.59f, -0.22f)
                    lineToRelative(1.92f, -3.32f)
                    curveToRelative(0.12f, -0.22f, 0.07f, -0.47f, -0.12f, -0.61f)
                    lineTo(19.14f, 12.94f)
                    close()
                    moveTo(12.0f, 15.6f)
                    curveToRelative(-1.98f, 0.0f, -3.6f, -1.62f, -3.6f, -3.6f)
                    reflectiveCurveToRelative(1.62f, -3.6f, 3.6f, -3.6f)
                    reflectiveCurveToRelative(3.6f, 1.62f, 3.6f, 3.6f)
                    reflectiveCurveToRelative(-1.62f, 3.6f, -3.6f, 3.6f)
                    close()
                }
            }.build()
            _settings = icon
            return icon
        }

    private var _swapHoriz: ImageVector? = null

    val SwapHoriz: ImageVector
        get() {
            _swapHoriz?.let { return it }
            val icon = ImageVector.Builder(
                name = "SwapHoriz",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(6.99f, 11.0f)
                    lineTo(3.0f, 15.0f)
                    lineToRelative(3.99f, 4.0f)
                    verticalLineToRelative(-3.0f)
                    horizontalLineTo(14.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineTo(6.99f)
                    verticalLineToRelative(-3.0f)
                    close()
                    moveTo(21.0f, 9.0f)
                    lineToRelative(-3.99f, -4.0f)
                    verticalLineToRelative(3.0f)
                    horizontalLineTo(10.0f)
                    verticalLineToRelative(2.0f)
                    horizontalLineToRelative(7.01f)
                    verticalLineToRelative(3.0f)
                    lineTo(21.0f, 9.0f)
                    close()
                }
            }.build()
            _swapHoriz = icon
            return icon
        }

    private var _videoFile: ImageVector? = null

    val VideoFile: ImageVector
        get() {
            _videoFile?.let { return it }
            val icon = ImageVector.Builder(
                name = "VideoFile",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(14.0f, 2.0f)
                    horizontalLineTo(6.01f)
                    curveToRelative(-1.1f, 0.0f, -2.0f, 0.89f, -2.0f, 2.0f)
                    lineTo(4.0f, 20.0f)
                    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                    horizontalLineToRelative(12.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    lineTo(14.0f, 2.0f)
                    close()
                    moveTo(13.0f, 9.0f)
                    verticalLineTo(3.5f)
                    lineTo(18.5f, 9.0f)
                    horizontalLineTo(13.0f)
                    close()
                    moveTo(14.0f, 14.0f)
                    lineToRelative(2.0f, -1.06f)
                    verticalLineToRelative(4.12f)
                    lineTo(14.0f, 16.0f)
                    verticalLineToRelative(1.0f)
                    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
                    horizontalLineTo(9.0f)
                    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
                    verticalLineToRelative(-4.0f)
                    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
                    horizontalLineToRelative(4.0f)
                    curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
                    verticalLineTo(14.0f)
                    close()
                }
            }.build()
            _videoFile = icon
            return icon
        }

    private var _viewList: ImageVector? = null

    val ViewList: ImageVector
        get() {
            _viewList?.let { return it }
            val icon = ImageVector.Builder(
                name = "ViewList",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = true,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(3.0f, 14.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineTo(3.0f)
                    verticalLineTo(14.0f)
                    close()
                    moveTo(3.0f, 19.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineTo(3.0f)
                    verticalLineTo(19.0f)
                    close()
                    moveTo(3.0f, 9.0f)
                    horizontalLineToRelative(4.0f)
                    verticalLineTo(5.0f)
                    horizontalLineTo(3.0f)
                    verticalLineTo(9.0f)
                    close()
                    moveTo(8.0f, 14.0f)
                    horizontalLineToRelative(13.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineTo(8.0f)
                    verticalLineTo(14.0f)
                    close()
                    moveTo(8.0f, 19.0f)
                    horizontalLineToRelative(13.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineTo(8.0f)
                    verticalLineTo(19.0f)
                    close()
                    moveTo(8.0f, 5.0f)
                    verticalLineToRelative(4.0f)
                    horizontalLineToRelative(13.0f)
                    verticalLineTo(5.0f)
                    horizontalLineTo(8.0f)
                    close()
                }
            }.build()
            _viewList = icon
            return icon
        }

    private var _visibility: ImageVector? = null

    val Visibility: ImageVector
        get() {
            _visibility?.let { return it }
            val icon = ImageVector.Builder(
                name = "Visibility",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 4.5f)
                    curveTo(7.0f, 4.5f, 2.73f, 7.61f, 1.0f, 12.0f)
                    curveToRelative(1.73f, 4.39f, 6.0f, 7.5f, 11.0f, 7.5f)
                    reflectiveCurveToRelative(9.27f, -3.11f, 11.0f, -7.5f)
                    curveToRelative(-1.73f, -4.39f, -6.0f, -7.5f, -11.0f, -7.5f)
                    close()
                    moveTo(12.0f, 17.0f)
                    curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
                    reflectiveCurveToRelative(2.24f, -5.0f, 5.0f, -5.0f)
                    reflectiveCurveToRelative(5.0f, 2.24f, 5.0f, 5.0f)
                    reflectiveCurveToRelative(-2.24f, 5.0f, -5.0f, 5.0f)
                    close()
                    moveTo(12.0f, 9.0f)
                    curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
                    reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
                    reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
                    reflectiveCurveToRelative(-1.34f, -3.0f, -3.0f, -3.0f)
                    close()
                }
            }.build()
            _visibility = icon
            return icon
        }

    private var _visibilityOff: ImageVector? = null

    val VisibilityOff: ImageVector
        get() {
            _visibilityOff?.let { return it }
            val icon = ImageVector.Builder(
                name = "VisibilityOff",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(12.0f, 7.0f)
                    curveToRelative(2.76f, 0.0f, 5.0f, 2.24f, 5.0f, 5.0f)
                    curveToRelative(0.0f, 0.65f, -0.13f, 1.26f, -0.36f, 1.83f)
                    lineToRelative(2.92f, 2.92f)
                    curveToRelative(1.51f, -1.26f, 2.7f, -2.89f, 3.43f, -4.75f)
                    curveToRelative(-1.73f, -4.39f, -6.0f, -7.5f, -11.0f, -7.5f)
                    curveToRelative(-1.4f, 0.0f, -2.74f, 0.25f, -3.98f, 0.7f)
                    lineToRelative(2.16f, 2.16f)
                    curveTo(10.74f, 7.13f, 11.35f, 7.0f, 12.0f, 7.0f)
                    close()
                    moveTo(2.0f, 4.27f)
                    lineToRelative(2.28f, 2.28f)
                    lineToRelative(0.46f, 0.46f)
                    curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1.0f, 12.0f)
                    curveToRelative(1.73f, 4.39f, 6.0f, 7.5f, 11.0f, 7.5f)
                    curveToRelative(1.55f, 0.0f, 3.03f, -0.3f, 4.38f, -0.84f)
                    lineToRelative(0.42f, 0.42f)
                    lineTo(19.73f, 22.0f)
                    lineTo(21.0f, 20.73f)
                    lineTo(3.27f, 3.0f)
                    lineTo(2.0f, 4.27f)
                    close()
                    moveTo(7.53f, 9.8f)
                    lineToRelative(1.55f, 1.55f)
                    curveToRelative(-0.05f, 0.21f, -0.08f, 0.43f, -0.08f, 0.65f)
                    curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
                    curveToRelative(0.22f, 0.0f, 0.44f, -0.03f, 0.65f, -0.08f)
                    lineToRelative(1.55f, 1.55f)
                    curveToRelative(-0.67f, 0.33f, -1.41f, 0.53f, -2.2f, 0.53f)
                    curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
                    curveToRelative(0.0f, -0.79f, 0.2f, -1.53f, 0.53f, -2.2f)
                    close()
                    moveTo(11.84f, 9.02f)
                    lineToRelative(3.15f, 3.15f)
                    lineToRelative(0.02f, -0.16f)
                    curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
                    lineToRelative(-0.17f, 0.01f)
                    close()
                }
            }.build()
            _visibilityOff = icon
            return icon
        }

    private var _warning: ImageVector? = null

    val Warning: ImageVector
        get() {
            _warning?.let { return it }
            val icon = ImageVector.Builder(
                name = "Warning",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(1.0f, 21.0f)
                    horizontalLineToRelative(22.0f)
                    lineTo(12.0f, 2.0f)
                    lineTo(1.0f, 21.0f)
                    close()
                    moveTo(13.0f, 18.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-2.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(2.0f)
                    close()
                    moveTo(13.0f, 14.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(4.0f)
                    close()
                }
            }.build()
            _warning = icon
            return icon
        }
}
