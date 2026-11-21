// ============================================================
// Public landing page: send an already-authorised owner straight in.
// ============================================================

import { observeAuth, loadOwnerProfile } from "./auth.js";

observeAuth(async (user) => {
    if (!user) return;

    try {
        const owner = await loadOwnerProfile(user);
        if (owner) {
            window.location.replace("dashboard.html");
        }
    } catch {
        // The public landing page remains usable if the profile check fails.
    }
});
