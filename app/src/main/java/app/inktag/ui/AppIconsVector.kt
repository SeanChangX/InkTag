package app.inktag.ui

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Icons missing from material-icons-extended. */
object InkIcons {
    /** Eraser (outline), matching the Material "ink eraser" glyph. */
    val Eraser: ImageVector by lazy {
        materialIcon(name = "InkTag.Eraser") {
            materialPath {
                moveTo(16.24f, 3.56f); lineTo(21.19f, 8.5f)
                curveTo(21.97f, 9.29f, 21.97f, 10.55f, 21.19f, 11.34f)
                lineTo(12.0f, 20.53f)
                curveTo(10.44f, 22.09f, 7.91f, 22.09f, 6.34f, 20.53f)
                lineTo(2.81f, 17.0f)
                curveTo(2.03f, 16.21f, 2.03f, 14.95f, 2.81f, 14.16f)
                lineTo(13.41f, 3.56f)
                curveTo(14.2f, 2.78f, 15.46f, 2.78f, 16.24f, 3.56f); close()
                moveTo(4.22f, 15.58f); lineTo(7.76f, 19.11f)
                curveTo(8.54f, 19.9f, 9.8f, 19.9f, 10.59f, 19.11f)
                lineTo(14.12f, 15.58f); lineTo(9.17f, 10.63f); lineTo(4.22f, 15.58f); close()
                moveTo(14.0f, 20.0f); lineTo(21.0f, 20.0f); lineTo(21.0f, 22.0f); lineTo(12.0f, 22.0f); close()
            }
        }
    }
}
