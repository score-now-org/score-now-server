package com.scorenow.scorenow_api.domain.match.controller;

import com.scorenow.scorenow_api.domain.match.dto.request.CommentaryCreateRequest;
import com.scorenow.scorenow_api.domain.match.dto.response.AdminMatchCommentaryResponse;
import com.scorenow.scorenow_api.global.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Admin Match Commentary API", description = "경기 중계 멘트 관련 API")
public interface AdminMatchCommentaryApiDocs {

    @Operation(
            summary = "중계 멘트 등록",
            description = """
                    특정 경기에 새로운 중계 멘트를 등록합니다.
                    multipart/form-data 요청이며 data 파트에는 content, highlighted, recordEnabled를 전달합니다.
                    image 파트는 선택 값입니다.
                    등록 성공 시 응답 data는 없습니다.
                    """
    )
    ApiResponse<Void> createCommentary(
            @Parameter(description = "중계 멘트를 등록할 경기 ID", required = true) Long matchId,
            @Parameter(description = "중계 멘트 정보. content, highlighted, recordEnabled 포함", required = true) CommentaryCreateRequest request,
            @Parameter(description = "첨부할 이미지 파일") MultipartFile image);

    @Operation(
            summary = "중계 멘트 목록 조회",
            description = """
                    특정 경기에 등록된 중계 멘트 목록을 조회합니다.
                    중계글 기록 저장 ON 상태에서 작성된 중계 멘트만 조회됩니다.
                    응답은 commentaryId, content, imageUrl, highlighted, createdAt을 포함합니다.
                    """
    )
    ApiResponse<List<AdminMatchCommentaryResponse>> getCommentaries(
            @Parameter(description = "중계 멘트 목록을 조회할 경기 ID", required = true) Long matchId);

    @Operation(
            summary = "중계 멘트 삭제",
            description = """
                    해당 경기의 중계글 모음에 표시되는 중계 멘트를 삭제합니다.
                    현재 표시 중인 글을 삭제하면 다음 앱 경기 목록·상세 조회에서 현재 멘트와 강조 여부가 null로 표시됩니다.
                    """,
            responses = {
                    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
                    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "해당 경기의 중계글 모음에서 삭제할 멘트를 찾을 수 없음")
            }
    )
    ApiResponse<Void> deleteCommentary(
            @Parameter(description = "경기 ID", required = true) Long matchId,
            @Parameter(description = "삭제할 중계 멘트 ID", required = true) String commentaryId);
}
