package com.d2gsia.app.analyzer.feign.mapper;

import com.d2gsia.app.analyzer.feign.request.MatchStartRequest;
import com.d2gsia.app.analyzer.model.DotaAnalyst;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface FeignMapper {

    @Mapping(target = "matchId", source = "matchId")
    MatchStartRequest toMatchStartRequest(DotaAnalyst dotaAnalyst, String matchId);
}