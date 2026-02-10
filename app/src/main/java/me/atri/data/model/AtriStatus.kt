package me.atri.data.model

sealed class AtriStatus(open val text: String) {
    object Thinking : AtriStatus("纱雾在想...")
    object Idle : AtriStatus("等你哦")

    companion object {
        fun idle(): AtriStatus = Idle
    }
}
