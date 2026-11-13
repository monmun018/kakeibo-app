package kakeibo.api.error;

import java.util.Map;

/** Standard HTTP error response envelope wrapping an {@link ApiError}. */
public record ApiErrorResponse(ApiError error) {
    /** Creates an {@link ApiErrorResponse} with the given error code and message, and null details. */
    public static ApiErrorResponse of(String code, String message) {
        return new ApiErrorResponse(new ApiError(code, message, null));
    }

    /** Creates an {@link ApiErrorResponse} with the given error code, message, and details map. */
    public static ApiErrorResponse of(String code, String message, Map<String, Object> details) {
        return new ApiErrorResponse(new ApiError(code, message, details));
    }
}
