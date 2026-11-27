package in.trading.backend.security;

import in.trading.backend.config.TradingProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the single dashboard user from ADMIN_USERNAME / ADMIN_PASSWORD on first
 * start. There is no sign-up page, so nobody else can register on the server.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    static final int MIN_PASSWORD_LENGTH = 12;

    private final UserAccounts users;
    private final TradingProperties.Security cfg;

    public AdminBootstrap(UserAccounts users, TradingProperties properties) {
        this.users = users;
        this.cfg = properties.security();
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean passwordSet = cfg.adminPassword() != null && !cfg.adminPassword().isBlank();
        if (users.count() > 0) {
            if (passwordSet) {
                log.info("A user already exists; ADMIN_PASSWORD is ignored and can be removed from .env");
            }
            return;
        }
        if (cfg.adminUsername() == null || cfg.adminUsername().isBlank() || !passwordSet) {
            log.warn("No dashboard user exists. Set ADMIN_USERNAME and ADMIN_PASSWORD and restart.");
            return;
        }
        if (cfg.adminPassword().length() < MIN_PASSWORD_LENGTH) {
            log.error("ADMIN_PASSWORD must be at least {} characters; user not created", MIN_PASSWORD_LENGTH);
            return;
        }
        users.create(cfg.adminUsername().trim(), cfg.adminPassword());
        log.info("Created dashboard user '{}'. Sign in and set up your authenticator app, "
                + "then remove ADMIN_PASSWORD from .env.", cfg.adminUsername().trim());
    }
}
