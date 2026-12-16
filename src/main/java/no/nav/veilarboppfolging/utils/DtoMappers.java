package no.nav.veilarboppfolging.utils;

import no.nav.pto_schema.kafka.json.topic.SisteTilordnetVeilederV1;
import no.nav.veilarboppfolging.controller.response.*;
import no.nav.veilarboppfolging.domain.AvslutningStatusData;
import no.nav.veilarboppfolging.kafka.dto.OppfolgingsperiodeDTO;
import no.nav.veilarboppfolging.repository.entity.KvpPeriodeEntity;
import no.nav.veilarboppfolging.repository.entity.MaalEntity;
import no.nav.veilarboppfolging.repository.entity.OppfolgingsperiodeEntity;
import no.nav.veilarboppfolging.repository.entity.VeilederTilordningEntity;

import java.util.Collections;
import java.util.Optional;

import static java.util.stream.Collectors.toList;

public class DtoMappers {

    public static Maal tilDto(MaalEntity malData) {
        return new Maal(
            malData.getMal(),
            malData.getEndretAvFormattert(),
            malData.getDato()
        );
    }

    public static Maal tilDto(Optional<MaalEntity> malData) {
        if (malData.isPresent()) {
            return tilDto(malData.get());
        } else {
            return new Maal(null, null, null);
        }
    }

    public static AvslutningsStatusDto tilDto(AvslutningStatusData avslutningStatusData) {
        return new AvslutningsStatusDto(
                avslutningStatusData.getKanAvslutte(),
                avslutningStatusData.getUnderOppfolging(),
                avslutningStatusData.getUnderKvp(),
                avslutningStatusData.getHarAktiveTiltaksdeltakelser(),
                avslutningStatusData.getErDeltakerIUngdomsprogrammet(),
                avslutningStatusData.getErArbeidssoeker(),
                avslutningStatusData.getHarAap(),
                avslutningStatusData.getErSykmeldtUtenArbeidsgiver()
        );
    }

    public static OppfolgingPeriodeDTO tilOppfolgingPeriodeDTO(OppfolgingsperiodeEntity oppfolgingsperiode, boolean erInternBruker) {
        return new OppfolgingPeriodeDTO(
                oppfolgingsperiode.getUuid(),
                erInternBruker ? oppfolgingsperiode.getAktorId() : null,
                erInternBruker ? oppfolgingsperiode.getAvsluttetAv() : null,
                oppfolgingsperiode.getStartDato(),
                oppfolgingsperiode.getSluttDato(),
                erInternBruker ? oppfolgingsperiode.getBegrunnelse() : null,
                Optional.of(oppfolgingsperiode.getKvpPerioder()).orElseGet(Collections::emptyList)
                        .stream().map(DtoMappers::tilDTO).collect(toList())
        );
    }

    public static SisteTilordnetVeilederV1 tilSisteTilordnetVeilederKafkaDTO(VeilederTilordningEntity tilordning) {
        return new SisteTilordnetVeilederV1(
                tilordning.getAktorId(),
                tilordning.getVeilederId(),
                tilordning.getSistOppdatert()
        );
    }

    public static OppfolgingsperiodeDTO tilOppfolgingsperiodeDTO(OppfolgingsperiodeEntity oppfolgingsperiode) {
        return new OppfolgingsperiodeDTO(
                oppfolgingsperiode.getUuid().toString(),
                oppfolgingsperiode.getStartDato(),
                oppfolgingsperiode.getSluttDato(),
                oppfolgingsperiode.getAktorId(),
                Optional.ofNullable(oppfolgingsperiode.getStartetBegrunnelse()).map(b -> b.toStartetBegrunnelseDTO()).orElse(null)
        );
    }

    public static OppfolgingPeriodeMinimalDTO tilOppfolgingPeriodeMinimalDTO(OppfolgingsperiodeEntity oppfolgingsperiode) {
        return new OppfolgingPeriodeMinimalDTO(
                oppfolgingsperiode.getUuid(),
                oppfolgingsperiode.getStartDato(),
                oppfolgingsperiode.getSluttDato()
        );
    }

    public static KvpPeriodeDTO tilDTO(KvpPeriodeEntity kvp) {
        return new KvpPeriodeDTO(kvp.getOpprettetDato(), kvp.getAvsluttetDato());
    }

}
