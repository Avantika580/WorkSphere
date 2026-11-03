package com.worksphere.backend.support;

import com.worksphere.backend.exception.GlobalExceptionHandler;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public final class ControllerTestSupport {

    private ControllerTestSupport() {
    }

    /** MockMvc around one controller + the real GlobalExceptionHandler + bean validation. */
    public static MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    /** What the JWT filter would put in place: the authentication name is the user id. */
    public static Authentication user(long id) {
        TestingAuthenticationToken token = new TestingAuthenticationToken(String.valueOf(id), "n/a");
        token.setAuthenticated(true);
        return token;
    }
}
