package com.elearning.menu.dto;

import com.elearning.menu.entity.SectionModule;
import com.elearning.menu.entity.Submodule;
import com.elearning.menu.entity.SystemModule;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class MenuDtos {
    private MenuDtos() {
    }

    // ---------- requests ----------

    public record SectionRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 20) String color,
            int sortOrder,
            Boolean status
    ) {
    }

    public record ModuleRequest(
            @NotNull Long sectionModuleId,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 150) String slugname,
            @Size(max = 50) String icon,
            @Size(max = 255) String description,
            @Size(max = 100) String accessName,
            int sortOrder,
            Boolean active
    ) {
    }

    public record SubmoduleRequest(
            @NotNull Long moduleId,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 50) String icon,
            @NotBlank @Size(max = 200) String route,
            @Size(max = 100) String accessName,
            int sortOrder,
            Boolean active
    ) {
    }

    // ---------- responses ----------

    public record SubmoduleResponse(Long id, Long moduleId, String name, String icon, String route,
                                    String accessName, int sortOrder, boolean active) {
        public static SubmoduleResponse from(Submodule s) {
            return new SubmoduleResponse(s.getId(), s.getModule().getId(), s.getName(), s.getIcon(), s.getRoute(),
                    s.getAccessName(), s.getSortOrder(), s.isActive());
        }
    }

    public record ModuleResponse(Long id, Long sectionModuleId, String name, String slugname, String icon,
                                 String description, String accessName, int sortOrder, boolean active,
                                 List<SubmoduleResponse> children) {
        public static ModuleResponse from(SystemModule m, List<SubmoduleResponse> children) {
            return new ModuleResponse(m.getId(), m.getSectionModule().getId(), m.getName(), m.getSlugname(),
                    m.getIcon(), m.getDescription(), m.getAccessName(), m.getSortOrder(), m.isActive(), children);
        }
    }

    public record SectionResponse(Long id, String name, String color, int sortOrder, boolean status,
                                  List<ModuleResponse> children) {
        public static SectionResponse from(SectionModule s, List<ModuleResponse> children) {
            return new SectionResponse(s.getId(), s.getName(), s.getColor(), s.getSortOrder(), s.isStatus(), children);
        }
    }
}
