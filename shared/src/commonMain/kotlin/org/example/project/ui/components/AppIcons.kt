package org.example.project.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object AppIcons {
    val BarChart: ImageVector by lazy {
        icon(name = "BarChart", pathData = "M3,20H21V22H3ZM4,11H8V18H4ZM10,3H14V18H10ZM16,7H20V18H16Z")
    }

    val Warehouse: ImageVector by lazy {
        icon(
            name = "Warehouse",
            pathData = "M22,21V7L12,3L2,7V21H8V13H16V21H22ZM11,19H9V17H11V19ZM15,19H13V17H15V19ZM13,16H11V14H13V16Z",
        )
    }

    val InventoryBox: ImageVector by lazy {
        icon(
            name = "InventoryBox",
            pathData = "M21,16.5C21,16.88 20.79,17.21 20.47,17.38L12.57,21.82C12.41,21.94 12.21,22 12,22C11.79,22 11.59,21.94 11.43,21.82L3.53,17.38C3.21,17.21 3,16.88 3,16.5V7.5C3,7.12 3.21,6.79 3.53,6.62L11.43,2.18C11.59,2.06 11.79,2 12,2C12.21,2 12.41,2.06 12.57,2.18L20.47,6.62C20.79,6.79 21,7.12 21,7.5V16.5ZM12,4.15L6.04,7.5L12,10.85L17.96,7.5L12,4.15ZM5,15.91L11,19.29V12.58L5,9.21V15.91ZM19,15.91V9.21L13,12.58V19.29L19,15.91Z",
        )
    }

    val Refresh: ImageVector by lazy {
        icon(
            name = "Refresh",
            pathData = "M17.65,6.35C16.2,4.9 14.21,4 12,4C7.58,4 4.01,7.58 4.01,12C4.01,16.42 7.58,20 12,20C15.73,20 18.84,17.45 19.73,14H17.65C16.83,16.33 14.61,18 12,18C8.69,18 6,15.31 6,12C6,8.69 8.69,6 12,6C13.66,6 15.14,6.69 16.22,7.78L13,11H20V4L17.65,6.35Z",
        )
    }

    val Logout: ImageVector by lazy {
        icon(
            name = "Logout",
            pathData = "M17,7L15.59,8.41L18.17,11H8V13H18.17L15.59,15.58L17,17L22,12L17,7ZM4,5H12V3H4C2.9,3 2,3.9 2,5V19C2,20.1 2.9,21 4,21H12V19H4V5Z",
            autoMirrored = true,
        )
    }

    val Search: ImageVector by lazy {
        icon(
            name = "Search",
            pathData = "M15.5,14H14.71L14.43,13.73C15.41,12.59 16,11.11 16,9.5C16,5.91 13.09,3 9.5,3C5.91,3 3,5.91 3,9.5C3,13.09 5.91,16 9.5,16C11.11,16 12.59,15.41 13.73,14.43L14,14.71V15.5L19,20.49L20.49,19L15.5,14ZM9.5,14C7.01,14 5,11.99 5,9.5C5,7.01 7.01,5 9.5,5C11.99,5 14,7.01 14,9.5C14,11.99 11.99,14 9.5,14Z",
        )
    }

    val Add: ImageVector by lazy {
        icon(
            name = "Add",
            pathData = "M19,13H13V19H11V13H5V11H11V5H13V11H19V13Z",
        )
    }

    val Delete: ImageVector by lazy {
        icon(
            name = "Delete",
            pathData = "M6,19C6,20.1 6.9,21 8,21H16C17.1,21 18,20.1 18,19V7H6V19ZM8,9H16V19H8V9ZM15.5,4L14.5,3H9.5L8.5,4H5V6H19V4H15.5Z",
        )
    }

    val Close: ImageVector by lazy {
        icon(
            name = "Close",
            pathData = "M19,6.41L17.59,5L12,10.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L12,13.41L17.59,19L19,17.59L13.41,12L19,6.41Z",
        )
    }

    val Check: ImageVector by lazy {
        icon(
            name = "Check",
            pathData = "M9,16.17L4.83,12L3.41,13.41L9,19L21,7L19.59,5.59L9,16.17Z",
        )
    }

    val Warning: ImageVector by lazy {
        icon(
            name = "Warning",
            pathData = "M1,21H23L12,2L1,21ZM13,18H11V16H13V18ZM13,14H11V10H13V14Z",
        )
    }

    val ContentCopy: ImageVector by lazy {
        icon(
            name = "ContentCopy",
            pathData = "M16,1H4C2.9,1 2,1.9 2,3V17H4V3H16V1ZM19,5H8C6.9,5 6,5.9 6,7V21C6,22.1 6.9,23 8,23H19C20.1,23 21,22.1 21,21V7C21,5.9 20.1,5 19,5ZM19,21H8V7H19V21Z",
        )
    }

    val Download: ImageVector by lazy {
        icon(
            name = "Download",
            pathData = "M5,20H19V18H5M19,9H15V3H9V9H5L12,16L19,9Z",
        )
    }

    val History: ImageVector by lazy {
        icon(
            name = "History",
            pathData = "M13,3C8.03,3 4,7.03 4,12H1L4.89,15.89L4.96,16.03L9,12H6C6,8.13 9.13,5 13,5C16.87,5 20,8.13 20,12C20,15.87 16.87,19 13,19C11.07,19 9.32,18.21 8.06,16.94L6.64,18.36C8.27,19.99 10.51,21 13,21C17.97,21 22,16.97 22,12C22,7.03 17.97,3 13,3ZM12,8V13L16.28,15.54L17,14.33L13.5,12.25V8H12Z",
        )
    }

    val OrderList: ImageVector by lazy {
        icon(
            name = "OrderList",
            pathData = "M19,3H14.82C14.4,1.84 13.3,1 12,1C10.7,1 9.6,1.84 9.18,3H5C3.9,3 3,3.9 3,5V19C3,20.1 3.9,21 5,21H19C20.1,21 21,20.1 21,19V5C21,3.9 20.1,3 19,3ZM12,3C12.55,3 13,3.45 13,4C13,4.55 12.55,5 12,5C11.45,5 11,4.55 11,4C11,3.45 11.45,3 12,3ZM14,17H7V15H14V17ZM17,13H7V11H17V13ZM17,9H7V7H17V9Z",
        )
    }

    val ChevronDown: ImageVector by lazy {
        icon(
            name = "ChevronDown",
            pathData = "M7.41,8.59L12,13.17L16.59,8.59L18,10L12,16L6,10L7.41,8.59Z",
        )
    }

    val ChevronUp: ImageVector by lazy {
        icon(
            name = "ChevronUp",
            pathData = "M7.41,15.41L12,10.83L16.59,15.41L18,14L12,8L6,14L7.41,15.41Z",
        )
    }

    val ChevronForward: ImageVector by lazy {
        icon(
            name = "ChevronForward",
            pathData = "M10,6L8.59,7.41L13.17,12L8.59,16.59L10,18L16,12L10,6Z",
            autoMirrored = true,
        )
    }

    val Tune: ImageVector by lazy {
        icon(
            name = "Tune",
            pathData = "M3,17V19H9V17H3ZM3,5V7H13V5H3ZM13,21V19H21V17H13V15H11V21H13ZM7,9V11H3V13H7V15H9V9H7ZM21,13V11H11V13H21ZM15,9H17V7H21V5H17V3H15V9Z",
        )
    }

    val Person: ImageVector by lazy {
        icon(
            name = "Person",
            pathData = "M12,12C14.21,12 16,10.21 16,8C16,5.79 14.21,4 12,4C9.79,4 8,5.79 8,8C8,10.21 9.79,12 12,12ZM12,14C9.33,14 4,15.34 4,18V20H20V18C20,15.34 14.67,14 12,14Z",
        )
    }

    val Undo: ImageVector by lazy {
        icon(
            name = "Undo",
            pathData = "M12.5,8C9.85,8 7.45,9 5.6,10.6L2,7V16H11L7.38,12.38C8.77,11.22 10.54,10.5 12.5,10.5C16.04,10.5 19.05,12.81 20.1,16L22.47,15.22C21.08,11.03 17.15,8 12.5,8Z",
            autoMirrored = true,
        )
    }

    /** Outlined 24×24 `light_mode` — centered hollow circle with 8 radial stroke rays. */
    val Sun: ImageVector by lazy {
        outlinedIcon(
            name = "Sun",
            pathData = "M12,8A4,4 0 1,1 12,16A4,4 0 1,1 12,8Z" +
                "M12,2.5V5M12,19V21.5M2.5,12H5M19,12H21.5" +
                "M5.2,5.2L7,7M17,17L18.8,18.8M5.2,18.8L7,17M17,7L18.8,5.2",
        )
    }

    /** Outlined 24×24 `dark_mode` — crisp hollow crescent stroke. */
    val Moon: ImageVector by lazy {
        outlinedIcon(
            name = "Moon",
            pathData = "M21,12.79A9,9 0 1,1 11.21,3A7,7 0 0,0 21,12.79Z",
        )
    }

    /** Material Symbols `person_add` — substitute supervisor tile. */
    val PersonAdd: ImageVector by lazy {
        icon(
            name = "PersonAdd",
            pathData = "M15,12C17.33,12 19,10.33 19,8C19,5.67 17.33,4 15,4C12.67,4 11,5.67 11,8C11,10.33 12.67,12 15,12ZM6,10V7H4V10H1V12H4V15H6V12H9V10H6ZM15,14C12.33,14 7,15.33 7,18V20H23V18C23,15.33 17.67,14 15,14Z",
        )
    }

    /** Material Symbols `restore` — restored draft notice. */
    val Restore: ImageVector by lazy {
        icon(
            name = "Restore",
            pathData = "M13,3C8.03,3 4,7.03 4,12H1L4.89,15.89L4.96,16.03L9,12H6C6,8.13 9.13,5 13,5C16.87,5 20,8.13 20,12C20,15.87 16.87,19 13,19C11.07,19 9.32,18.21 8.06,16.94L6.64,18.36C8.27,19.99 10.51,21 13,21C17.97,21 22,16.97 22,12C22,7.03 17.97,3 13,3ZM12,8V13L16.28,15.54L17,14.33L13.5,12.25V8H12Z",
        )
    }

    /** Material Symbols `swap_horiz` — change active shift. */
    val SwapHoriz: ImageVector by lazy {
        icon(
            name = "SwapHoriz",
            pathData = "M6.99,11L3,15L6.99,19V16H14V14H6.99V11ZM21,9L17.01,5V8H10V10H17.01V13L21,9Z",
        )
    }

    /** Material Symbols `receipt_long` — sticky draft dock. */
    val ReceiptLong: ImageVector by lazy {
        icon(
            name = "ReceiptLong",
            pathData = "M19.5,3.5L18,2L16.5,3.5L15,2L13.5,3.5L12,2L10.5,3.5L9,2L7.5,3.5L6,2L4.5,3.5L3,2V22L4.5,20.5L6,22L7.5,20.5L9,22L10.5,20.5L12,22L13.5,20.5L15,22L16.5,20.5L18,22L19.5,20.5L21,22V2L19.5,3.5ZM19,19.09H5V4.91H19V19.09ZM6,15H18V17H6V15ZM6,11H18V13H6V11ZM6,7H18V9H6V7Z",
        )
    }

    /** Material Symbols `remove` — stepper decrease. */
    val Remove: ImageVector by lazy {
        icon(
            name = "Remove",
            pathData = "M19,13H5V11H19V13Z",
        )
    }

    /** Material Symbols `arrow_back` — dock trailing affordance. */
    val ArrowBack: ImageVector by lazy {
        icon(
            name = "ArrowBack",
            pathData = "M20,11H7.83L13.42,5.41L12,4L4,12L12,20L13.42,18.59L7.83,13H20V11Z",
            autoMirrored = true,
        )
    }

    /** Material Symbols `visibility` — show password. */
    val Visibility: ImageVector by lazy {
        icon(
            name = "Visibility",
            pathData = "M12,4.5C7,4.5 2.73,7.61 1,12C2.73,16.39 7,19.5 12,19.5C17,19.5 21.27,16.39 23,12C21.27,7.61 17,4.5 12,4.5ZM12,17C9.24,17 7,14.76 7,12C7,9.24 9.24,7 12,7C14.76,7 17,9.24 17,12C17,14.76 14.76,17 12,17ZM12,9C10.34,9 9,10.34 9,12C9,13.66 10.34,15 12,15C13.66,15 15,13.66 15,12C15,10.34 13.66,9 12,9Z",
        )
    }

    /** Material Symbols `visibility_off` — hide password. */
    val VisibilityOff: ImageVector by lazy {
        icon(
            name = "VisibilityOff",
            pathData = "M12,7C14.76,7 17,9.24 17,12C17,12.64 16.87,13.26 16.64,13.83L19.56,16.75C21.07,15.49 22.26,13.86 23,12C21.27,7.61 17,4.5 12,4.5C10.6,4.5 9.26,4.75 8.03,5.23L10.16,7.36C10.71,7.13 11.33,7 12,7ZM2,4.27L4.28,6.55L4.73,7C3.08,8.3 1.78,10.02 1,12C2.73,16.39 7,19.5 12,19.5C13.55,19.5 15.03,19.2 16.38,18.66L16.8,19.08L19.73,22L21,20.73L3.27,3L2,4.27ZM7.53,9.8L9.08,11.35C9.03,11.56 9,11.78 9,12C9,13.66 10.34,15 12,15C12.22,15 12.44,14.97 12.65,14.92L14.2,16.47C13.53,16.8 12.79,17 12,17C9.24,17 7,14.76 7,12C7,11.21 7.2,10.47 7.53,9.8ZM11.47,11.7L12.3,12.53C12.3,12.56 12.3,12.58 12.3,12.6C12.3,12.86 12.2,13.09 12.03,13.26C11.86,13.43 11.63,13.53 11.37,13.53C11.34,13.53 11.32,13.53 11.29,13.53L11.47,11.7Z",
        )
    }

    /** Material Symbols `lock` — change password action. */
    val Lock: ImageVector by lazy {
        icon(
            name = "Lock",
            pathData = "M18,8H17V6C17,3.24 14.76,1 12,1C9.24,1 7,3.24 7,6V8H6C4.9,8 4,8.9 4,10V20C4,21.1 4.9,22 6,22H18C19.1,22 20,21.1 20,20V10C20,8.9 19.1,8 18,8ZM12,17C10.9,17 10,16.1 10,15C10,13.9 10.9,13 12,13C13.1,13 14,13.9 14,15C14,16.1 13.1,17 12,17ZM15.1,8H8.9V6C8.9,4.29 10.29,2.9 12,2.9C13.71,2.9 15.1,4.29 15.1,6V8Z",
        )
    }

    /** Material Symbols `more_vert` — overflow menu trigger. */
    val MoreVert: ImageVector by lazy {
        icon(
            name = "MoreVert",
            pathData = "M12,8C13.1,8 14,7.1 14,6C14,4.9 13.1,4 12,4C10.9,4 10,4.9 10,6C10,7.1 10.9,8 12,8ZM12,10C10.9,10 10,10.9 10,12C10,13.1 10.9,14 12,14C13.1,14 14,13.1 14,12C14,10.9 13.1,10 12,10ZM12,16C10.9,16 10,16.9 10,18C10,19.1 10.9,20 12,20C13.1,20 14,19.1 14,18C14,16.9 13.1,16 12,16Z",
        )
    }

    private fun icon(
        name: String,
        pathData: String,
        autoMirrored: Boolean = false,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirrored,
    ).apply {
        addPath(
            pathData = addPathNodes(pathData),
            fill = SolidColor(Color.Black),
        )
    }.build()

    private fun outlinedIcon(
        name: String,
        pathData: String,
        strokeWidth: Float = 1.9f,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = addPathNodes(pathData),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()
}
