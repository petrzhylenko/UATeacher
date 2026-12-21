package ua.uateacher.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.api.security.LoginFlow;
import ua.uateacher.contract.api.AuthApi;
import ua.uateacher.contract.model.LoginChallengeRequest;
import ua.uateacher.contract.model.LoginChallengeResponse;
import ua.uateacher.contract.model.MeResponse;
import ua.uateacher.contract.model.ParentLoginRequest;
import ua.uateacher.contract.model.TotpCodeRequest;
import ua.uateacher.contract.model.TotpSetupResponse;

/** Parent login: password, then TOTP or its first setup (ARCH-06 §4.2). */
@RestController
@RequiredArgsConstructor
public class ParentAuthController implements AuthApi {
    private final LoginFlow login;

    @Override
    public LoginChallengeResponse parentLogin(ParentLoginRequest body) {
        return login.parentPassword(body.email(), body.password());
    }

    @Override
    public TotpSetupResponse parentTotpSetup(LoginChallengeRequest body) {
        return login.parentTotpSetup(body.challengeId());
    }

    @Override
    public MeResponse parentTotpSetupConfirm(TotpCodeRequest body) {
        return login.parentTotpSetupConfirm(body.challengeId(), body.code());
    }

    @Override
    public MeResponse parentTotp(TotpCodeRequest body) {
        return login.parentTotp(body.challengeId(), body.code());
    }

    @Override
    public void parentLogout() {
        login.logout();
    }
}
