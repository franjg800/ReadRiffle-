package com.readriffle.app.data.tts

/**
 * Una voz del motor de texto a voz que el usuario puede elegir para la narración, ya filtrada
 * (mismo idioma, sin requerir red) y con una etiqueta pensada para mostrar en la interfaz --
 * el nombre interno de [android.speech.tts.Voice] suele ser un identificador críptico, así que
 * aquí solo se guarda [id] (ese nombre interno, para volver a seleccionarla) y una [label] legible.
 */
data class NarrationVoiceOption(
    val id: String,
    val label: String
)
