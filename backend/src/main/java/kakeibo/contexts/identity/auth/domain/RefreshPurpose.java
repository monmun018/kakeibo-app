package kakeibo.contexts.identity.auth.domain;

/** Classifies whether a refresh call serves active foreground usage or background polling/SSE. */
public enum RefreshPurpose {
    FOREGROUND,
    BACKGROUND
}
