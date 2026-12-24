package com.scorenow.scorenow_api.domain.admin.forbiddenword;

import java.util.List;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ForbiddenWordFilter {
    private final ForbiddenWordRepository repository;
    public record FilteredPair(String first, String second) { }

    public String apply(String text, int maxLength) {
        text = validateLength(text, maxLength);
        if (text == null || text.isBlank()) return text;
        return replace(text, maxLength, repository.findAllForFiltering());
    }

    public FilteredPair applyPair(String first, int firstLimit, String second, int secondLimit) {
        first = validateLength(first, firstLimit);
        second = validateLength(second, secondLimit);
        if ((first == null || first.isBlank()) && (second == null || second.isBlank())) return new FilteredPair(first, second);
        // ponytail: read rules once per write for cross-server consistency; use a shared invalidated cache if traffic warrants it.
        List<ForbiddenWord> rules = repository.findAllForFiltering();
        return new FilteredPair(replace(first, firstLimit, rules), replace(second, secondLimit, rules));
    }

    private String validateLength(String text, int maxLength) {
        if (text == null) return null;
        text = text.trim();
        if (text.length() > maxLength)
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "입력 글자 수가 제한을 초과했습니다.");
        return text;
    }

    private String replace(String text, int maxLength, List<ForbiddenWord> rules) {
        if (text == null || text.isBlank()) return text;
        if (rules.isEmpty()) return text;
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < text.length();) {
            int end = index;
            for (ForbiddenWord rule : rules) {
                end = matchEnd(text, index, rule.getWord());
                if (end > index) {
                    result.append(rule.getReplacement());
                    break;
                }
            }
            if (end == index) result.append(text.charAt(index++));
            else index = end;
            if (result.length() > maxLength)
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "금칙어 변환 후 글자 수가 제한을 초과했습니다.");
        }
        return result.toString();
    }

    // 일치한 부분만 치환하고 나머지 본문의 공백·기호와 대소문자는 보존한다.
    private int matchEnd(String text, int start, String word) {
        // 경기 해설에 자주 쓰는 "공격의 시발점"은 그대로 둔다.
        if (word.equals("시발") && text.startsWith("시발점", start)) return start;
        int offset = start;
        for (int i = 0; i < word.length(); i++) {
            char expected = fold(word.charAt(i));
            while (offset < text.length() && fold(text.charAt(offset)) != expected) {
                if (i == 0 || !Character.isLetterOrDigit(expected)
                        || Character.isLetterOrDigit(text.charAt(offset))) return start;
                offset++;
            }
            if (offset == text.length()) return start;
            offset++;
        }
        return offset;
    }

    private char fold(char c) {
        // 전각 영문과 숫자를 반각으로 비교한다.
        if (c >= '\uFF01' && c <= '\uFF5E') c -= 0xFEE0;
        return Character.toLowerCase(c);
    }
}
