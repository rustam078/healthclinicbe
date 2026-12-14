package com.clinic.controller;

import com.clinic.dto.ApiResponse;
import com.clinic.dto.PageResponse;
import com.clinic.dto.SearchFilter;
import com.clinic.dto.StatusChangeDto;
import com.clinic.dto.ValidationGroups.OnCreate;
import com.clinic.dto.WalkInRequestDto;
import com.clinic.dto.WalkInResponseDto;
import com.clinic.enums.Action;
import com.clinic.enums.Module;
import com.clinic.enums.WalkInStatus;
import com.clinic.security.AccessGuard;
import com.clinic.security.ModuleAccess;
import com.clinic.service.WalkInService;
import com.clinic.util.Enums;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Guest / walk-in doctor visits without mandatory patient registration or tokens. */
@RestController
@RequestMapping("/api/walk-ins")
@ModuleAccess(Module.APPOINTMENT)
@RequiredArgsConstructor
public class WalkInController {

    private final WalkInService walkInService;
    private final AccessGuard accessGuard;

    @GetMapping
    public ApiResponse<PageResponse<WalkInRequestDto>> list(SearchFilter filter) {
        return ApiResponse.ok(walkInService.page(filter));
    }

    @GetMapping("/{id}")
    public ApiResponse<WalkInRequestDto> get(@PathVariable Long id) {
        return ApiResponse.ok(walkInService.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WalkInRequestDto> create(@Validated(OnCreate.class) @RequestBody WalkInRequestDto dto) {
        accessGuard.requireAction(Action.WALK_IN_CREATE);
        return ApiResponse.ok("Walk-in request sent to doctor", walkInService.create(dto));
    }

    @PatchMapping("/{id}/respond")
    public ApiResponse<WalkInRequestDto> respond(@PathVariable Long id, @Valid @RequestBody WalkInResponseDto response) {
        accessGuard.requireAction(Action.WALK_IN_RESPOND);
        return ApiResponse.ok("Response saved", walkInService.respond(id, response));
    }

    @PatchMapping("/{id}/note")
    public ApiResponse<WalkInRequestDto> updateNote(@PathVariable Long id, @Valid @RequestBody NoteRequest body) {
        accessGuard.requireAction(Action.WALK_IN_RESPOND);
        return ApiResponse.ok("Note saved", walkInService.updateNote(id, body.note()));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<WalkInRequestDto> changeStatus(@PathVariable Long id, @Valid @RequestBody StatusChangeDto change) {
        WalkInStatus target = Enums.require(WalkInStatus.class, change.status());
        if (target == WalkInStatus.CHECKED_IN || target == WalkInStatus.COMPLETED) {
            accessGuard.requireAction(Action.WALK_IN_RESPOND);
        } else if (target == WalkInStatus.CANCELLED) {
            accessGuard.requireAction(Action.WALK_IN_CREATE);
        }
        return ApiResponse.ok("Walk-in status updated", walkInService.changeStatus(id, change));
    }

    public record NoteRequest(@Size(max = 500, message = "Note must be at most 500 characters") String note) {
    }
}
