package com.daydose.app.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter fun frequencyToString(v: Frequency): String = v.name
    @TypeConverter fun stringToFrequency(v: String): Frequency = Frequency.valueOf(v)
    @TypeConverter fun shapeToString(v: PillShape): String = v.name
    @TypeConverter fun stringToShape(v: String): PillShape = PillShape.valueOf(v)
    @TypeConverter fun alertToString(v: AlertStyle): String = v.name
    @TypeConverter fun stringToAlert(v: String): AlertStyle = runCatching { AlertStyle.valueOf(v) }.getOrDefault(AlertStyle.FULL_SCREEN)
    @TypeConverter fun kindToString(v: ContactKind): String = v.name
    @TypeConverter fun stringToKind(v: String): ContactKind = runCatching { ContactKind.valueOf(v) }.getOrDefault(ContactKind.DOCTOR)
    @TypeConverter fun statusToString(v: DoseStatus): String = v.name
    @TypeConverter fun stringToStatus(v: String): DoseStatus = runCatching { DoseStatus.valueOf(v) }.getOrDefault(DoseStatus.UNCONFIRMED)
}
