package com.example.securityalarm;

import com.google.firebase.database.FirebaseDatabase;

final class FirebaseDatabaseConfig {

    static final String DATABASE_URL =
            "https://security-alarm-8067b-default-rtdb.asia-southeast1.firebasedatabase.app";

    private FirebaseDatabaseConfig() {
    }

    static FirebaseDatabase getDatabase() {
        return FirebaseDatabase.getInstance(DATABASE_URL);
    }
}
