// ============================================================
// Safe owner provisioning screen
// ============================================================

import { observeAuth, loadOwnerProfile, logout } from "./auth.js";
import { toast } from "./ui.js";

const uidElement = document.getElementById("owner-uid");
const emailElement = document.getElementById("owner-email");
const copyButton = document.getElementById("copy-uid");
const refreshButton = document.getElementById("refresh-access");
const logoutButton = document.getElementById("access-logout");

let currentUid = "";

observeAuth(async (user) => {
    if (!user) {
        window.location.replace("login.html");
        return;
    }

    try {
        const owner = await loadOwnerProfile(user);
        if (owner) {
            window.location.replace("dashboard.html");
            return;
        }
        currentUid = user.uid;
        uidElement.textContent = user.uid;
        emailElement.textContent = user.email || user.phoneNumber || "Signed-in account";
    } catch (error) {
        console.error(error);
        uidElement.textContent = user.uid;
        emailElement.textContent = user.email || user.phoneNumber || "Signed-in account";
        toast("Could not verify the owner profile. Check that the backend is running and owners/{uid} is active.", "error");
    }

    document.documentElement.classList.remove("auth-pending");
    document.body.classList.remove("auth-pending");
});

copyButton.addEventListener("click", async () => {
    if (!currentUid) return;
    try {
        await navigator.clipboard.writeText(currentUid);
        toast("Owner UID copied.");
    } catch {
        toast("Could not copy automatically. Select the UID and copy it manually.", "warning");
    }
});

refreshButton.addEventListener("click", () => window.location.reload());
logoutButton.addEventListener("click", () => logout());
