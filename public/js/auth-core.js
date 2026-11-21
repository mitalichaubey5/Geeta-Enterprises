// ============================================================
// Firebase auth-state primitives shared by auth.js and api.js
// ============================================================

import { auth } from "./firebase.js";
import { onAuthStateChanged, signOut } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";

export function observeAuth(callback) {
    return onAuthStateChanged(auth, callback);
}

export function waitForAuthState() {
    return new Promise((resolve) => {
        const unsubscribe = onAuthStateChanged(auth, (user) => {
            unsubscribe();
            resolve(user);
        });
    });
}

let activeSignOut = null;

export function signOutFirebase() {
    if (!activeSignOut) {
        activeSignOut = signOut(auth).finally(() => {
            activeSignOut = null;
        });
    }
    return activeSignOut;
}
