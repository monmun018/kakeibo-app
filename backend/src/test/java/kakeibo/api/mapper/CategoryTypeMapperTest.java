package kakeibo.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.api.contract.categories.CategoryTypeDto;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;

class CategoryTypeMapperTest {

    @Test
    void mapsEveryCategoryTypeDtoToDomain() {
        assertThat(CategoryTypeMapper.toDomain(CategoryTypeDto.INCOME)).isEqualTo(CategoryType.INCOME);
        assertThat(CategoryTypeMapper.toDomain(CategoryTypeDto.EXPENSE))
                .isEqualTo(CategoryType.EXPENSE);
        assertThat(CategoryTypeMapper.toDomain(null)).isNull();
    }

    @Test
    void mapsEveryDomainCategoryTypeToDto() {
        assertThat(CategoryTypeMapper.toDto(CategoryType.INCOME)).isEqualTo(CategoryTypeDto.INCOME);
        assertThat(CategoryTypeMapper.toDto(CategoryType.EXPENSE)).isEqualTo(CategoryTypeDto.EXPENSE);
        assertThat(CategoryTypeMapper.toDto(null)).isNull();
    }
}
