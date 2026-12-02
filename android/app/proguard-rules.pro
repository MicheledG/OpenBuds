# Rules are added beside the code that needs them.

# Glance runs on WorkManager, whose Room database is created by reflection
# (WorkDatabase_Impl); without this the release build crashes at startup.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
