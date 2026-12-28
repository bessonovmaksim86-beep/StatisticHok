# ProGuard/R8. Приложение собрано без минификации (isMinifyEnabled = false),
# поэтому правила не нужны; файл оставлен на случай включения R8 в релизе.

# Room генерирует реализации DAO — они не должны вырезаться.
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *