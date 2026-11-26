package com.npjourney.common.converter;

import com.npjourney.common.enums.JourneyStatus;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class JourneyStatusConverter extends AbstractDbValueConverter<JourneyStatus> {

    public JourneyStatusConverter() {
        super(JourneyStatus.class);
    }
}
