package ljl.bilibili.userservice.service.auth;

import ljl.bilibili.userservice.model.bo.UserAuthBO;
import ljl.bilibili.userservice.model.request.auth.MailNumberLoginRequest;
import ljl.bilibili.userservice.model.request.auth.PasswordLoginRequest;
import ljl.bilibili.userservice.model.request.auth.PhoneNumberLoginRequest;
import ljl.bilibili.userservice.model.response.auth.CaptchaResponse;

public interface LoginService {

    UserAuthBO loginByPassword(PasswordLoginRequest passwordLoginRequest);
    UserAuthBO adminLoginByPassword(PasswordLoginRequest passwordLoginRequest);

    UserAuthBO loginByEmail(MailNumberLoginRequest mailNumberLoginRequest);
    UserAuthBO adminLoginByEmail(MailNumberLoginRequest mailNumberLoginRequest);

    UserAuthBO loginByPhoneNumber(PhoneNumberLoginRequest phoneNumberLoginRequest);
    UserAuthBO adminLoginByPhoneNumber(PhoneNumberLoginRequest phoneNumberLoginRequest);

    CaptchaResponse getCaptcha();

    void sendPhoneVerificationCode(String phoneNumber,Integer type);

    void sendMailVerificationCode(String mailNumber,Integer type);

    void destroyShortToken(String shortToken);
}
