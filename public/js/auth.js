// ============================================================
// Authentication and owner authorisation
// ============================================================

import { auth } from "./firebase.js";
import { api, ApiError } from "./api.js";
import { observeAuth, waitForAuthState, signOutFirebase } from "./auth-core.js";
import {
    signInWithEmailAndPassword,
    sendPasswordResetEmail,
    reauthenticateWithCredential,
    verifyBeforeUpdateEmail,
    EmailAuthProvider
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";

export { observeAuth, waitForAuthState };

let session = { user: null, owner: null };

const PENDING_EMAIL_CHANGE_KEY = "geeta.ownerEmailChangePending";
const EMAIL_CHANGE_TTL_MS = 30 * 60 * 1000;

function createEmailChangeNonce() {
    const bytes = new Uint8Array(16);
    if (!globalThis.crypto?.getRandomValues) {
        throw new Error("Secure random generation is unavailable. Use HTTPS or localhost.");
    }
    globalThis.crypto.getRandomValues(bytes);
    return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function storePendingOwnerEmailChange(record) {
    if (!globalThis.localStorage) {
        throw new Error("Browser storage is unavailable. Use the same browser to open the verification link.");
    }
    globalThis.localStorage.setItem(PENDING_EMAIL_CHANGE_KEY, JSON.stringify(record));
}

export function readPendingOwnerEmailChange() {
    try {
        const raw = globalThis.localStorage?.getItem(PENDING_EMAIL_CHANGE_KEY);
        return raw ? JSON.parse(raw) : null;
    } catch {
        return null;
    }
}

export function clearPendingOwnerEmailChange() {
    try {
        globalThis.localStorage?.removeItem(PENDING_EMAIL_CHANGE_KEY);
    } catch {
        // Best-effort cleanup only.
    }
}

export function getSession() {
    return session;
}

export function getOwnerId() {
    if (!session.owner?.id) {
        throw new Error("Owner session is not ready.");
    }
    return session.owner.id;
}

export async function loadOwnerProfile(user) {
    if (!user) return null;

    let owner;
    try {
        owner = await api.me();
    } catch (error) {
        if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
            return null;
        }
        throw new Error(error instanceof Error ? error.message : "Owner verification failed.");
    }

    if (owner.role !== "owner" || owner.active !== true) {
        return null;
    }

    return { ...owner, id: owner.uid || owner.id };
}

function renderOwnerVerificationError(error) {
    const message = error instanceof Error ? error.message : String(error || "Unknown error");
    const host = document.body || document.documentElement;

    host.innerHTML = `
        <div class="startup-error" role="alert" style="min-height:100vh;display:grid;place-items:center;padding:24px;background:#eef3f4;font-family:Segoe UI,Arial,sans-serif;color:#102a33;">
            <div style="width:min(520px,100%);padding:28px;border-radius:16px;background:#fff;box-shadow:0 18px 50px rgba(16,42,51,.14);border-top:4px solid #c2413a;">
                <div style="display:flex;align-items:center;gap:12px;margin-bottom:12px;">
                    <span style="display:grid;place-items:center;width:42px;height:42px;border-radius:12px;background:#fdecea;color:#8f2d28;font-weight:800;font-size:20px;">!</span>
                    <h1 style="margin:0;font-size:20px;">We could not verify your access</h1>
                </div>
                <p style="margin:0 0 10px;color:#5e7680;line-height:1.6;">
                    The app could not contact the owner service. No business data was changed.
                    Check your connection and that the backend is running, then try again.
                </p>
                <p id="startup-error-message" style="margin:0 0 18px;padding:10px 12px;border-radius:8px;background:#fff4df;color:#8a5a08;font-size:13px;word-break:break-word;"></p>
                <div style="display:flex;flex-wrap:wrap;gap:10px;">
                    <button type="button" id="startup-retry" class="btn btn-primary">Try again</button>
                    <button type="button" id="startup-logout" class="btn btn-ghost">Back to login</button>
                </div>
            </div>
        </div>`;

    const detail = host.querySelector("#startup-error-message");
    if (detail) detail.textContent = message;

    host.querySelector("#startup-retry")?.addEventListener("click", () => window.location.reload());
    host.querySelector("#startup-logout")?.addEventListener("click", () => {
        logout().catch(() => window.location.replace("login.html"));
    });
}

export async function requireOwner() {
    try {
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
    } catch (error) {
        console.error("Owner verification failed:", error);
        try {
            renderOwnerVerificationError(error);
        } catch (renderError) {
            console.error("Could not render owner verification error:", renderError);
            const host = document.body || document.documentElement;
            host.textContent = "We could not verify your access. Please refresh the page or return to login.";
        }
        return null;
    }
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

export async function startOwnerEmailChange(newEmail, currentPassword) {
    const sessionOwner = getSession().owner;
    if (!sessionOwner || sessionOwner.role !== "owner" || sessionOwner.active !== true) {
        throw new Error("Only the active owner can change the sign-in email.");
    }

    const user = auth.currentUser;
    if (!user || !user.email || !user.uid) {
        throw new Error("Sign in with the owner email account before changing the email.");
    }
    if (sessionOwner.id && sessionOwner.id !== user.uid) {
        throw new Error("The owner session does not match the signed-in account.");
    }

    const normalizedNewEmail = String(newEmail || "").trim().toLowerCase();
    const normalizedCurrentEmail = String(user.email || "").trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedNewEmail)) {
        throw new Error("Enter a valid new email address.");
    }
    if (normalizedNewEmail === normalizedCurrentEmail) {
        throw new Error("The new email must be different from the current sign-in email.");
    }
    if (!currentPassword) {
        throw new Error("Enter the current owner password to continue.");
    }

    // Do not pre-check email availability with fetchSignInMethodsForEmail().
    // Email Enumeration Protection can return an empty list for an existing email.
    // Firebase's verifyBeforeUpdateEmail() below is the authoritative check and
    // reports auth/email-already-in-use when the address is already registered.
    const credential = EmailAuthProvider.credential(normalizedCurrentEmail, currentPassword);
    await reauthenticateWithCredential(user, credential);

    const nonce = createEmailChangeNonce();
    const returnUrl = new URL("./admin-settings.html", window.location.href);
    returnUrl.searchParams.set("emailChangeVerification", "success");
    returnUrl.searchParams.set("emailChangeNonce", nonce);
    const actionCodeSettings = {
        url: returnUrl.toString(),
        handleCodeInApp: false
    };

    storePendingOwnerEmailChange({
        expectedEmail: normalizedNewEmail,
        uid: user.uid,
        nonce,
        createdAt: Date.now(),
        expiresAt: Date.now() + EMAIL_CHANGE_TTL_MS
    });

    try {
        return await verifyBeforeUpdateEmail(user, normalizedNewEmail, actionCodeSettings);
    } catch (error) {
        clearPendingOwnerEmailChange();
        throw error;
    }
}

export async function requestPasswordReset(email) {
    return sendPasswordResetEmail(auth, email.trim());
}

export async function signOutSession() {
    await signOutFirebase();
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
        "auth/email-already-in-use": "That email is already registered in Firebase Authentication. The owner account was not changed; stop and check the Firebase Console.",
        "auth/requires-recent-login": "For security, sign out and sign in again, then retry.",
        "auth/operation-not-allowed": "This sign-in method is not enabled in Firebase Authentication.",
        "auth/unauthorized-domain": "This website domain is not authorised in Firebase Authentication."
    };

    return messages[code] || error?.message || "Sign-in failed. Please try again.";
}
