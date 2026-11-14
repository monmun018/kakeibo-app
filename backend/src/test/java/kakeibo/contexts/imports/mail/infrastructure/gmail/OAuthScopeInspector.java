package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.util.Set;

/** Reads the authoritative granted-scope metadata for one transient OAuth access token. */
@FunctionalInterface
interface OAuthScopeInspector {

    /** Returns the scopes currently granted to the supplied transient token. */
    Set<String> inspectGrantedScopes(String accessToken);
}
