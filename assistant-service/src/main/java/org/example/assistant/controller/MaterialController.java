package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.io.CourseMaterialLoader;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "课程资料读取与出处对照")
@RestController
@RequestMapping("/api/materials")
@RequiredArgsConstructor
public class MaterialController {

    private final CourseMaterialLoader courseMaterialLoader;

    @Operation(summary = "获取当前加载的课程资料章节树与原文")
    @GetMapping("/current")
    public Result<CourseMaterialLoader.CourseDocument> currentMaterial() {
        return Result.ok(courseMaterialLoader.loadCurrentMaterial());
    }
}
