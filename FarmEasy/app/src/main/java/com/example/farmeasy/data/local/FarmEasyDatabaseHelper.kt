package com.example.farmeasy.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class FarmEasyDatabaseHelper(context: Context, databaseName: String = DATABASE_NAME) : SQLiteOpenHelper(
    context,
    databaseName,
    null,
    DATABASE_VERSION
) {

    internal val vault = PrivateRecords(databaseName)

    override fun onConfigure(db: SQLiteDatabase) {
        db.rawQuery("PRAGMA secure_delete=ON",null).use { check(it.moveToFirst() && it.getInt(0)==1) }
    }

    private fun protect(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE private_records(kind TEXT NOT NULL,id TEXT NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(kind,id))")
        com.example.farmeasy.data.local.dao.migrateRecords(db,vault)
    }

    companion object {
        const val DATABASE_NAME = "farmeasy_local.db"
        const val DATABASE_VERSION = 3

        // Table names
        const val TABLE_FARMS = "farms"
        const val TABLE_CROPS = "crops"
        const val TABLE_DISEASE_ANALYSIS = "disease_analysis"
        const val TABLE_SOIL_ASSESSMENT = "soil_assessment"
        const val TABLE_RECOMMENDATIONS = "recommendations"
        const val TABLE_WEATHER = "weather_cache"
        const val TABLE_CHAT = "chat_messages"
        const val TABLE_NOTIFICATIONS = "notifications"
        const val TABLE_PREFERENCES = "user_preferences"
    }

    override fun onCreate(db: SQLiteDatabase) {
        // Farms
        db.execSQL("""
            CREATE TABLE $TABLE_FARMS (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                areaInAcres REAL NOT NULL,
                soilType TEXT NOT NULL,
                locationName TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                createdAt INTEGER NOT NULL
            );
        """.trimIndent())

        // Crops
        db.execSQL("""
            CREATE TABLE $TABLE_CROPS (
                id TEXT PRIMARY KEY,
                farmId TEXT NOT NULL,
                cropName TEXT NOT NULL,
                variety TEXT NOT NULL,
                sowingDate INTEGER NOT NULL,
                expectedHarvestDate INTEGER NOT NULL,
                growthStage TEXT NOT NULL,
                notes TEXT,
                FOREIGN KEY (farmId) REFERENCES $TABLE_FARMS(id) ON DELETE CASCADE
            );
        """.trimIndent())

        // Crop Disease Analyses
        db.execSQL("""
            CREATE TABLE $TABLE_DISEASE_ANALYSIS (
                id TEXT PRIMARY KEY,
                cropName TEXT NOT NULL,
                imageUri TEXT,
                conditionName TEXT NOT NULL,
                scientificName TEXT,
                confidence REAL NOT NULL,
                severity TEXT NOT NULL,
                symptoms TEXT,
                rootCause TEXT,
                biologicalTreatment TEXT,
                chemicalTreatment TEXT,
                preventiveMeasures TEXT,
                timestamp INTEGER NOT NULL,
                isModelAvailable INTEGER NOT NULL,
                isDemoResult INTEGER NOT NULL
            );
        """.trimIndent())

        // Soil Assessments
        db.execSQL("""
            CREATE TABLE $TABLE_SOIL_ASSESSMENT (
                id TEXT PRIMARY KEY,
                ph REAL NOT NULL,
                nitrogen REAL NOT NULL,
                phosphorus REAL NOT NULL,
                potassium REAL NOT NULL,
                moisturePercent REAL NOT NULL,
                soilType TEXT NOT NULL,
                intendedCrop TEXT NOT NULL,
                fertilityScore INTEGER NOT NULL,
                fertilityClass TEXT NOT NULL,
                organicCarbonStatus TEXT NOT NULL,
                fertilizerRecommendation TEXT NOT NULL,
                recommendedCrops TEXT NOT NULL,
                safetyNotice TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                isDemoResult INTEGER NOT NULL
            );
        """.trimIndent())

        // Recommendations
        db.execSQL("""
            CREATE TABLE $TABLE_RECOMMENDATIONS (
                id TEXT PRIMARY KEY,
                category TEXT NOT NULL,
                title TEXT NOT NULL,
                actionSuggested TEXT NOT NULL,
                rationale TEXT NOT NULL,
                safetyPrecautions TEXT NOT NULL,
                confidenceScore REAL NOT NULL,
                createdAt INTEGER NOT NULL
            );
        """.trimIndent())

        // Weather Cache
        db.execSQL("""
            CREATE TABLE $TABLE_WEATHER (
                id INTEGER PRIMARY KEY,
                locationName TEXT NOT NULL,
                temperature REAL NOT NULL,
                humidity INTEGER NOT NULL,
                windSpeed REAL NOT NULL,
                conditionDescription TEXT NOT NULL,
                precipitation REAL NOT NULL,
                advisoryNotice TEXT NOT NULL,
                forecastJson TEXT NOT NULL,
                lastUpdated INTEGER NOT NULL
            );
        """.trimIndent())

        // Chat messages
        db.execSQL("""
            CREATE TABLE $TABLE_CHAT (
                id TEXT PRIMARY KEY,
                sender TEXT NOT NULL,
                text TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                language TEXT NOT NULL,
                isDemoResponse INTEGER NOT NULL
            );
        """.trimIndent())

        // Notifications
        db.execSQL("""
            CREATE TABLE $TABLE_NOTIFICATIONS (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                message TEXT NOT NULL,
                category TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                isRead INTEGER NOT NULL
            );
        """.trimIndent())

        // Preferences & Offline settings
        db.execSQL("""
            CREATE TABLE $TABLE_PREFERENCES (
                prefKey TEXT PRIMARY KEY,
                prefValue TEXT NOT NULL
            );
        """.trimIndent())
        protect(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE $TABLE_DISEASE_ANALYSIS ADD COLUMN rootCause TEXT")
        if (oldVersion < 3) protect(db)
    }
}
