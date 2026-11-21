// ============================================================
// Geeta Enterprises ERP
// Central Firebase initialisation. Every module imports from here.
// Firebase JS SDK: 10.12.2
// ============================================================

import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js";
import { getAuth } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";
import { getFirestore } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js";

// Values are populated from the verified Firebase web-app configuration.
const firebaseConfig = {
    apiKey: "AIzaSyANK4yofYqHYLZ1f0_FZrqsBAsd9Sk6kmM",
    authDomain: "geeta-enterprises-db551.firebaseapp.com",
    projectId: "geeta-enterprises-db551",
    storageBucket: "geeta-enterprises-db551.firebasestorage.app",
    messagingSenderId: "1099399775373",
    appId: "1:1099399775373:web:053f278cddecdbe2058ec4"
};

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);

export { app, auth, db, firebaseConfig };
