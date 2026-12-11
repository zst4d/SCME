package com.zst4d.scme;

import com.zst4d.scme.config.ScmeConfig;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SCME (Streamlined Chunk Management Engine) entry point.
 *
 * <p>Milestone 0 scope: log the resolved configuration only. No scheduler,
 * no threads, and no Mixin behaviour are active yet. See ROADMAP.md.
 */
public final class ScmeMod implements ModInitializer {

    public static final String MOD_ID = "scme";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private ScmeMod() {
    }

    @Override
    public void onInitialize() {
        ScmeConfig config = ScmeConfig.resolved();
        LOGGER.info(
                "SCME initialising. availableProcessors={} workerBudget={} (reason: {}). "
                        + "Milestone 0: investigation only \u2014 no scheduling changes active.",
                config.availableProcessors(),
                config.workerBudget(),
                config.reason());
    }
}
