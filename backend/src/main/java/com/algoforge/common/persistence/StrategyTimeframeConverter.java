package com.algoforge.common.persistence;

import com.algoforge.enums.StrategyTimeframe;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Maps {@link StrategyTimeframe} to its exact MySQL ENUM literal ('1m'..'1d').
 */
@Converter
public class StrategyTimeframeConverter implements AttributeConverter<StrategyTimeframe, String> {

    @Override
    public String convertToDatabaseColumn(StrategyTimeframe attribute) {
        return attribute == null ? null : attribute.getCode();
    }

    @Override
    public StrategyTimeframe convertToEntityAttribute(String dbData) {
        return StrategyTimeframe.fromCode(dbData);
    }
}
