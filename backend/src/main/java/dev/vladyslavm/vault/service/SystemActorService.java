package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.User;
import org.springframework.stereotype.Service;

@Service
public class SystemActorService {

    public static final String SIMULATED_SENDER_NAME = "Simulated Sender";

    public boolean isSystemActor(User user) {
        return user != null
                && user.isDemo()
                && SIMULATED_SENDER_NAME.equalsIgnoreCase(user.getDisplayName());
    }
}
