package architecturefixture.controller;
import architecturefixture.infrastructure.ForbiddenMapper;
public class ForbiddenController {
    private final ForbiddenMapper mapper;
    public ForbiddenController(ForbiddenMapper mapper) { this.mapper=mapper; }
}
