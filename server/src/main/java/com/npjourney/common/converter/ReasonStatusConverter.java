package com.npjourney.common.converter;

import com.npjourney.common.enums.ReasonStatus;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class ReasonStatusConverter extends AbstractDbValueConverter<ReasonStatus> {

    public ReasonStatusConverter() {
        super(ReasonStatus.class);
    }
}
