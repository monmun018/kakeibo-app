package kakeibo.platform.security;

/** Sensitive operations requiring fresh step-up re-authentication proof. */
public enum ReauthAction {
    CHANGE_PASSWORD,
    CREATE_TRANSACTION_EXPORT,
    CREATE_BACKUP_EXPORT,
    DOWNLOAD_EXPORT_FILE,
    COMMIT_RESTORE,
    REVOKE_SESSION,
    REVOKE_ALL_SESSIONS
}
