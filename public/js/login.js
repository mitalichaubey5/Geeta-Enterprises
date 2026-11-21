// ============================================================
// Owner sign-in page
// ============================================================

import {
    observeAuth,
    loadOwnerProfile,
    loginWithEmail,
    loginWithGoogle,
    requestPasswordReset,
    authErrorMessage
} from "./auth.js";
import { escapeHtml } from "./ui.js";

const form = document.getElementById("login-form");
const emailInput = document.getElementById("email");
const passwordInput = document.getElementById("password");
const submitButton = document.getElementById("login-submit");
const googleButton = document.getElementById("google-login");
const resetButton = document.getElementById("forgot-password");
const toggleButton = document.getElementById("password-toggle");
const message = document.getElementById("auth-message");
const messageText = document.getElementById("auth-message-text");

function safeNextPage() {
    const next = new URLSearchParams(window.location.search).get("next");
    if (!next || next.includes("://") || next.startsWith("//") || !next.endsWith(".html")) {
        return "dashboard.html";
    }
    return next;
}

function showMessage(text, type = "error") {
    message.hidden = false;
    message.className = `auth-alert${type === "success" ? " success" : ""}`;
    message.querySelector("i").className = `fa-solid ${type === "success" ? "fa-circle-check" : "fa-circle-exclamation"}`;
    messageText.innerHTML = text;
}

function hideMessage() {
    message.hidden = true;
}

function setLoading(loading) {
    submitButton.disabled = loading;
    googleButton.disabled = loading;
    resetButton.disabled = loading;
    submitButton.innerHTML = loading
        ? '<i class="fa-solid fa-circle-notch fa-spin"></i> Signing in…'
        : '<i class="fa-solid fa-arrow-right-to-bracket"></i> Sign in securely';
}

function redirectIfOwner(user) {
    if (!user) return false;

    loadOwnerProfile(user)
        .then((owner) => {
            if (owner) {
                window.location.replace(safeNextPage());
                return;
            }

            showMessage(
                'This account is signed in but is not authorised as the shop owner. ' +
                '<a href="access-denied.html">View the owner setup steps</a>.'
            );
        })
        .catch((error) => {
            showMessage(escapeHtml(authErrorMessage(error)));
        });

    return true;
}

form.addEventListener("submit", async (event) => {
    event.preventDefault();
    hideMessage();

    const email = emailInput.value.trim();
    const password = passwordInput.value;

    if (!email || !password) {
        showMessage("Enter your email address and password.");
        return;
    }

    setLoading(true);
    try {
        const credential = await loginWithEmail(email, password);
        const owner = await loadOwnerProfile(credential.user);
        if (!owner) {
            showMessage(
                'This account is not authorised as the shop owner. ' +
                '<a href="access-denied.html">Open the owner setup instructions</a>.'
            );
            return;
        }
        window.location.replace(safeNextPage());
    } catch (error) {
        showMessage(escapeHtml(authErrorMessage(error)));
    } finally {
        setLoading(false);
    }
});

googleButton.addEventListener("click", async () => {
    hideMessage();
    setLoading(true);
    try {
        const credential = await loginWithGoogle();
        const owner = await loadOwnerProfile(credential.user);
        if (!owner) {
            showMessage(
                'This Google account is not authorised as the shop owner. ' +
                '<a href="access-denied.html">Open the owner setup instructions</a>.'
            );
            return;
        }
        window.location.replace(safeNextPage());
    } catch (error) {
        showMessage(escapeHtml(authErrorMessage(error)));
    } finally {
        setLoading(false);
    }
});

resetButton.addEventListener("click", async () => {
    hideMessage();
    const email = emailInput.value.trim();
    if (!email) {
        showMessage("Enter your email address first, then choose Forgot password.");
        emailInput.focus();
        return;
    }

    resetButton.disabled = true;
    try {
        await requestPasswordReset(email);
        showMessage("Password reset email sent. Check your inbox and spam folder.", "success");
    } catch (error) {
        showMessage(escapeHtml(authErrorMessage(error)));
    } finally {
        resetButton.disabled = false;
    }
});

toggleButton.addEventListener("click", () => {
    const showing = passwordInput.type === "text";
    passwordInput.type = showing ? "password" : "text";
    toggleButton.setAttribute("aria-label", showing ? "Show password" : "Hide password");
    toggleButton.innerHTML = `<i class="fa-solid ${showing ? "fa-eye" : "fa-eye-slash"}"></i>`;
});

observeAuth((user) => {
    if (user) redirectIfOwner(user);
});
