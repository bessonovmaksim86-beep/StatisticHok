package ru.hockey.stats.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Соответствие названий лиг из дампа старой базы кодам новой схемы.
 *
 * Тест появился после того, как финская лига не попала в LIIGA: в дампе она записана
 * кириллицей («SM-лига»), а сопоставление знало только латинское «SM-Liiga».
 */
class OldDataImporterTest {

    @Test
    void abbreviationsFromDump() {
        assertThat(OldDataImporter.mapLeague("КХЛ")).isEqualTo("KHL");
        assertThat(OldDataImporter.mapLeague("АХЛ")).isEqualTo("AHL");
        assertThat(OldDataImporter.mapLeague("ВХЛ")).isEqualTo("VHL");
        assertThat(OldDataImporter.mapLeague("SHL")).isEqualTo("SHL");
        assertThat(OldDataImporter.mapLeague("ДЕЛ")).isEqualTo("DEL");
        assertThat(OldDataImporter.mapLeague("ВШЛ")).isEqualTo("NLA");
        assertThat(OldDataImporter.mapLeague("Казахстан")).isEqualTo("KAZ");
    }

    @Test
    void finlandIsLiigaInAnySpelling() {
        assertThat(OldDataImporter.mapLeague("SM-лига")).isEqualTo("LIIGA");
        assertThat(OldDataImporter.mapLeague("SM-Liiga")).isEqualTo("LIIGA");
        assertThat(OldDataImporter.mapLeague("SM-liiga")).isEqualTo("LIIGA");
        assertThat(OldDataImporter.mapLeague(" SM-Лига ")).isEqualTo("LIIGA");
    }

    @Test
    void unknownLeagueFallsBackToOther() {
        assertThat(OldDataImporter.mapLeague(null)).isEqualTo("OTHER");
        assertThat(OldDataImporter.mapLeague("Экстралига")).isEqualTo("OTHER");
        assertThat(OldDataImporter.mapLeague("   ")).isEqualTo("OTHER");
    }
}
