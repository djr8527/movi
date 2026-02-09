package ljl.bilibili.userservice.service.auth;

import ljl.bilibili.userservice.model.request.auth.PasswordResetRequest;

public interface PasswordResetService {
    void passwordReset(PasswordResetRequest request);
}
