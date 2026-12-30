package ma.nobti.assist.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.assist.domain.AiFeature;
import ma.nobti.assist.domain.FeatureSwitch;
import ma.nobti.config.FeatureFlags;
import org.springframework.stereotype.Component;

/** The switches of the console. */
@Component
@RequiredArgsConstructor
public class FlagFeatureSwitch implements FeatureSwitch {

    private final FeatureFlags flags;

    @Override
    public boolean isOn(AiFeature feature) {
        return flags.isEnabled(feature.flag());
    }
}
