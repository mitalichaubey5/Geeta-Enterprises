// ============================================================
// Authentication and owner authorisation
// ============================================================

import { auth } from "./firebase.js";
import {
    onAuthStateChanged,
    signInWithEmailAndPassword,
    signInWithPopup,
    GoogleAuthProvider,
    sendPasswordResetEmail,
    signOut
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";

let session = { user: null, owner: null };

const API_BASE = (
    window.GEETA_API_BASE
    || document.querySelector('meta[name="geeta-api-base"]')?.getAttribute("content")
    || "http://localhost:8080/api"
).replace(/\/+$/, "");

export function getSession() {
    return session;
}

export function getOwnerId() {
    if (!session.owner?.id) {
        throw new Error("Owner session is not ready.");
    }
    return session.owner.id;
}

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

export async function loadOwnerProfile(user) {
    if (!user) return null;

    const token = await user.getIdToken();
    let response;
    try {
        response = await fetch(`${API_BASE}/auth/me`, {
            headers: {
                Accept: "application/json",
                Authorization: `Bearer ${token}`
            }
        });
    } catch {
        throw new Error("Cannot reach the API server. Start the backend and try again.");
    }

    if (response.status === 401 || response.status === 403) {
        return null;
    }
    if (!response.ok) {
        let message = `Owner verification failed with HTTP ${response.status}.`;
        try {
            const payload = await response.json();
            if (payload?.message) message = payload.message;
        } catch {
            // Keep the status-based message when the response is not JSON.
        }
        throw new Error(message);
    }

    const owner = await response.json();
    if (owner.role !== "owner" || owner.active !== true) {
        return null;
    }

    return { ...owner, id: owner.uid || owner.id };
}

export async function requireOwner() {
    const user = await waitForAuthState();

    if (!user) {
        const next = encodeURIComponent(
            `${window.location.pathname.split("/").pop() || "dashboard.html"}${window.location.search}`
        );
        window.location.replace(`login.html?next=${next}`);
        return null;
    }

    const owner = await loadOwnerProfile(user);
    if (!owner) {
        window.location.replace("access-denied.html");
        return null;
    }

    session = { user, owner };
    return session;
}

export async function requireSignedIn() {
    const user = await waitForAuthState();
    if (!user) {
        window.location.replace("login.html");
        return null;
    }
    session = { user, owner: null };
    return user;
}

export async function loginWithEmail(email, password) {
    return signInWithEmailAndPassword(auth, email.trim(), password);
}

export async function loginWithGoogle() {
    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: "select_account" });
    return signInWithPopup(auth, provider);
}

export async function requestPasswordReset(email) {
    return sendPasswordResetEmail(auth, email.trim());
}

export async function signOutSession() {
    await signOut(auth);
    session = { user: null, owner: null };
}

export async function logout() {
    await signOutSession();
    window.location.replace("login.html");
}

export function authErrorMessage(error) {
    const code = error?.code || "";

    const messages = {
        "auth/invalid-email": "That email address is not valid.",
        "auth/user-disabled": "This account has been disabled.",
        "auth/user-not-found": "No account exists for that email address.",
        "auth/wrong-password": "The password is incorrect.",
        "auth/invalid-credential": "Email or password is incorrect.",
        "auth/too-many-requests": "Too many attempts. Please wait and try again.",
        "auth/network-request-failed": "Network error. Check your internet connection.",
        "auth/popup-closed-by-user": "Google sign-in was closed before it completed.",
        "auth/popup-blocked": "Your browser blocked the Google sign-in popup.",
        "auth/operation-not-allowed": "This sign-in method is not enabled in Firebase Authentication.",
        "auth/unauthorized-domain": "This website domain is not authorised in Firebase Authentication."
    };

    return messages[code] || error?.message || "Sign-in failed. Please try again.";
}
