package ljl.bilibili.userservice.service.auth;

import ljl.bilibili.userservice.model.bo.UserAuthBO;
import ljl.bilibili.userservice.model.request.auth.RegisterRequest;

public interface RegisterService {
    UserAuthBO register(RegisterRequest registerRequest);
}
