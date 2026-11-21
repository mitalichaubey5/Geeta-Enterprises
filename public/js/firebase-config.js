// ============================================================
// Compatibility re-export.
// Firebase is initialised exactly once in js/firebase.js.
// New code must import from "./firebase.js" instead.
// ============================================================

export { app, auth, db, firebaseConfig } from "./firebase.js";
