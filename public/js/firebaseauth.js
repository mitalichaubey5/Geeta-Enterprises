// ============================================================
// Compatibility re-export.
// Firebase is initialised exactly once in js/firebase.js.
// Authentication helpers live in js/auth.js.
// ============================================================

export { app, auth, db, firebaseConfig } from "./firebase.js";
