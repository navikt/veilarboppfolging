package no.nav.veilarboppfolging.controller.v2;

import no.nav.common.types.identer.AktorId;
import no.nav.common.types.identer.Fnr;
import no.nav.common.types.identer.NavIdent;
import no.nav.veilarboppfolging.BadRequestException;
import no.nav.veilarboppfolging.controller.v2.request.AvsluttOppfolgingV2Request;
import no.nav.veilarboppfolging.controller.v2.response.UnderOppfolgingV2Response;
import no.nav.veilarboppfolging.oppfolgingsbruker.VeilederRegistrant;
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.ManuellAvregistrering;
import no.nav.veilarboppfolging.service.AuthService;
import no.nav.veilarboppfolging.service.AvsluttOppfolgingService;
import no.nav.veilarboppfolging.service.OppfolgingService;
import no.nav.veilarboppfolging.utils.auth.AuthorizeAktorId;
import no.nav.veilarboppfolging.utils.auth.AuthorizeFnr;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2/oppfolging")
public class OppfolgingV2Controller {

    private final OppfolgingService oppfolgingService;
    private final AvsluttOppfolgingService avsluttOppfolgingService;
    private final AuthService authService;

    @Autowired
    public OppfolgingV2Controller(OppfolgingService oppfolgingService, AvsluttOppfolgingService avsluttOppfolgingService, AuthService authService) {
        this.oppfolgingService = oppfolgingService;
        this.avsluttOppfolgingService = avsluttOppfolgingService;
        this.authService = authService;
    }

    @AuthorizeFnr(allowlist = {"veilarbvedtaksstotte", "veilarbdialog", "veilarbaktivitet", "veilarbregistrering", "veilarbportefolje"})
    @GetMapping(params = "fnr")
    public UnderOppfolgingV2Response underOppfolging(@RequestParam(value = "fnr") Fnr fnr) {
        return new UnderOppfolgingV2Response(oppfolgingService.erUnderOppfolging(fnr));
    }

    @AuthorizeAktorId(allowlist = {"veilarbvedtaksstotte", "veilarbdialog", "veilarbaktivitet", "veilarbregistrering", "veilarbportefolje"})
    @GetMapping(params = "aktorId")
    public UnderOppfolgingV2Response underOppfolging(@RequestParam(value = "aktorId") AktorId aktorId) {
        Fnr fnr = authService.getFnrOrThrow(aktorId);
        return underOppfolging(fnr);
    }

    @GetMapping
    public UnderOppfolgingV2Response underOppfolging() {
        if (!authService.erEksternBruker()) {
            throw new BadRequestException("Som internbruker/systembruker er aktorId eller fnr påkrevd");
        }
        Fnr fnr = Fnr.of(authService.getInnloggetBrukerIdent());
        return new UnderOppfolgingV2Response(oppfolgingService.erUnderOppfolging(fnr));
    }

    @PostMapping("/avslutt")
    public ResponseEntity<?> avsluttOppfolging(@RequestBody AvsluttOppfolgingV2Request request) {
        authService.skalVereInternBruker();
        var navIdent = NavIdent.of(authService.getInnloggetVeilederIdent());
        var aktorId = authService.getAktorIdOrThrow(request.getFnr());
        var avregistrering = new ManuellAvregistrering(aktorId, new VeilederRegistrant(navIdent), request.getBegrunnelse());
        avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

}
