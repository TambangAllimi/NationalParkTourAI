package com.npjourney.common.converter;

import com.npjourney.common.enums.DataSource;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class DataSourceConverter extends AbstractDbValueConverter<DataSource> {

    public DataSourceConverter() {
        super(DataSource.class);
    }
}
