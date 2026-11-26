package com.npjourney.common.converter;

import com.npjourney.common.enums.MatchStatus;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class MatchStatusConverter extends AbstractDbValueConverter<MatchStatus> {

    public MatchStatusConverter() {
        super(MatchStatus.class);
    }
}
