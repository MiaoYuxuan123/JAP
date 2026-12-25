package edu.nju.jap.teaching;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.service.support.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@RestController @RequestMapping("/api/teaching")
public class TeachingController {
    private final PracticeRecords records;
    final CurrentUserService current;final TeachingClassService classes;final TeachingMaterialService materials;final TeachingAssignmentService tasks;final TeachingDashboard dashboard;final TeachingSearch search;final TeachingAssistant assistant;final TeachingExport export;
    public TeachingController(CurrentUserService current,TeachingClassService classes,TeachingMaterialService materials,TeachingAssignmentService tasks,TeachingDashboard dashboard,TeachingSearch search,TeachingAssistant assistant,TeachingExport export,PracticeRecords records){this.records=records;this.current=current;this.classes=classes;this.materials=materials;this.tasks=tasks;this.dashboard=dashboard;this.search=search;this.assistant=assistant;this.export=export;}
    User user(HttpServletRequest req){return current.requireCurrent(req);}
    @GetMapping("/assignments/{id}/guide")
    public ApiResponse<?> guide(HttpServletRequest request,@PathVariable long id) {
        return ApiResponse.ok(tasks.guide(user(request),id));
    }
    @GetMapping("/assignments/{id}/guide/attachment")
    public ResponseEntity<?> guideAttachment(HttpServletRequest request,@PathVariable long id) {
        return tasks.guideAttachment(user(request),id).response();
    }
    @GetMapping("/dashboard") public ApiResponse<?> dashboard(HttpServletRequest r){return ApiResponse.ok(dashboard.get(user(r)));}
    @GetMapping("/dashboard/next-comment") public ApiResponse<?> nextComment(HttpServletRequest r){return ApiResponse.ok(dashboard.nextComment(user(r)));}
    @GetMapping("/classes") public ApiResponse<?> classes(HttpServletRequest r){return ApiResponse.ok(classes.list(user(r)));}
    @PostMapping("/classes") public ApiResponse<?> createClass(HttpServletRequest r,@RequestBody Map<String,Object>b){return ApiResponse.ok(classes.save(user(r),null,b));}
    @PutMapping("/classes/{id}") public ApiResponse<?> editClass(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){return ApiResponse.ok(classes.save(user(r),id,b));}
    @DeleteMapping("/classes/{id}") public ApiResponse<?> deleteClass(HttpServletRequest r,@PathVariable long id){classes.delete(user(r),id);return ApiResponse.ok("班级已删除",null);}
    @PostMapping("/classes/join") public ApiResponse<?> join(HttpServletRequest r,@RequestBody Map<String,Object>b){classes.join(user(r),required(b,"code",32));return ApiResponse.ok("已加入班级",null);}
    @DeleteMapping("/classes/{id}/membership")
    public ApiResponse<?> leaveClass(HttpServletRequest r, @PathVariable long id) {
        classes.leave(user(r), id);
        return ApiResponse.ok("已退出班级", null);
    }
    @PostMapping("/classes/{id}/reset-code") public ApiResponse<?> code(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(classes.resetCode(user(r),id));}
    @GetMapping("/classes/{id}/members") public ApiResponse<?> members(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(classes.members(user(r),id));}
    @PostMapping("/classes/{id}/members") public ApiResponse<?> add(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){classes.member(user(r),id,num(b.get("userId")),false);return ApiResponse.ok("学生已添加；已有任务需另行补发",null);}
    @DeleteMapping("/classes/{id}/members/{student}") public ApiResponse<?> remove(HttpServletRequest r,@PathVariable long id,@PathVariable long student){classes.member(user(r),id,student,true);return ApiResponse.ok("已移出班级，历史记录保留",null);}
    @GetMapping("/students") public ApiResponse<?> students(HttpServletRequest r,@RequestParam(defaultValue="") String keyword){return ApiResponse.ok(classes.students(user(r),keyword));}
    @GetMapping("/materials") public ApiResponse<?> materials(HttpServletRequest r){return ApiResponse.ok(materials.list(user(r)));}
    @GetMapping("/materials/{id}") public ApiResponse<?> material(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(materials.detail(user(r),id));}
    @PostMapping("/materials/{id}/study") public ApiResponse<?> study(HttpServletRequest r,@PathVariable long id){materials.study(user(r),id);return ApiResponse.ok("学习记录已保存",null);}
    @PostMapping("/materials/{id}/practice") public ApiResponse<?> practice(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){return ApiResponse.ok(materials.practice(user(r),id,b));}
    @PostMapping("/materials") public ApiResponse<?> createMaterial(HttpServletRequest r,@RequestBody Map<String,Object>b){return ApiResponse.ok(materials.save(user(r),null,b));}
    @PutMapping("/materials/{id}") public ApiResponse<?> editMaterial(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){return ApiResponse.ok(materials.save(user(r),id,b));}
    @DeleteMapping("/materials/{id}") public ApiResponse<?> deleteMaterial(HttpServletRequest r,@PathVariable long id){materials.delete(user(r),id);return ApiResponse.ok("案例已删除",null);}
    @PostMapping("/materials/{id}/gold") public ApiResponse<?> openGold(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(materials.openGold(user(r),id));}
    @PostMapping("/materials/{id}/gold/adopt") public ApiResponse<?> adoptGold(HttpServletRequest r,@PathVariable long id,
            @RequestBody(required=false) Map<String,Object> expected){
        return ApiResponse.ok(materials.adoptGold(user(r),id,expected));
    }
    @GetMapping("/assignments") public ApiResponse<?> tasks(HttpServletRequest r){return ApiResponse.ok(tasks.list(user(r)));}
    @GetMapping("/legacy-assignments") public ApiResponse<?> legacy(HttpServletRequest r){return ApiResponse.ok(tasks.legacy(user(r)));}
    @PostMapping("/assignments") public ApiResponse<?> create(HttpServletRequest r,@RequestBody Map<String,Object>b){return ApiResponse.ok(tasks.create(user(r),b));}
    @GetMapping("/assignments/{id}") public ApiResponse<?> detail(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(tasks.detail(user(r),id));}
    @GetMapping("/assignments/{id}/cases/{caseId}") public ApiResponse<?> caseView(HttpServletRequest r,@PathVariable long id,@PathVariable long caseId){return ApiResponse.ok(tasks.caseView(user(r),id,caseId));}
    @PutMapping("/assignments/{id}/cases/{caseId}/draft") public ApiResponse<?> draftCase(HttpServletRequest r,@PathVariable long id,@PathVariable long caseId,@RequestBody Map<String,Object>b){tasks.draftCase(user(r),id,caseId,b);return ApiResponse.ok("草稿已保存",null);}
    @PostMapping("/assignments/{id}/cases/{caseId}/submissions") public ApiResponse<?> submitCase(HttpServletRequest r,@PathVariable long id,@PathVariable long caseId,@RequestBody Map<String,Object>b){return ApiResponse.ok(tasks.submitCase(user(r),id,caseId,b));}
    @PutMapping("/assignments/{id}") public ApiResponse<?> update(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){return ApiResponse.ok(tasks.update(user(r),id,b));}
    @PostMapping("/assignments/{id}/supplement") public ApiResponse<?> supplement(HttpServletRequest r,@PathVariable long id){tasks.supplement(user(r),id);return ApiResponse.ok("已向新成员补发任务",null);}
    @PutMapping("/assignments/{id}/draft") public ApiResponse<?> draft(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){tasks.draft(user(r),id,b);return ApiResponse.ok("草稿已保存",null);}
    @PostMapping("/assignments/{id}/submissions") public ApiResponse<?> submit(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){return ApiResponse.ok(tasks.submit(user(r),id,b));}
    @GetMapping("/submissions/{id}") public ApiResponse<?> submission(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(tasks.submission(user(r),id));}
    @PostMapping("/submissions/{id}/comment") public ApiResponse<?> comment(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){tasks.comment(user(r),id,required(b,"comment",5000),b.containsKey("previous")?str(b,"previous"):null);return ApiResponse.ok("评语已保存",null);}
    @GetMapping("/mistakes") public ApiResponse<?> mistakes(HttpServletRequest r){return ApiResponse.ok(tasks.mistakes(user(r)));}
    @GetMapping("/practice/center") public ApiResponse<?> practiceCenter(HttpServletRequest r){return ApiResponse.ok(records.center(user(r)));}
    @GetMapping("/practice/history") public ApiResponse<?> history(HttpServletRequest r,@RequestParam(defaultValue="1") int page){return ApiResponse.ok(records.history(user(r),page));}
    @GetMapping("/practice/trend") public ApiResponse<?> trend(HttpServletRequest r){return ApiResponse.ok(records.trend(user(r)));}
    @GetMapping("/practice/attempts/{id}") public ApiResponse<?> practiceDetail(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(records.detail(user(r),id));}
    @GetMapping("/practice/training-attempts/{id}") public ApiResponse<?> trainingPracticeDetail(HttpServletRequest r,@PathVariable long id){return ApiResponse.ok(records.trainingDetail(user(r),id));}
    @PostMapping("/practice/review") public ApiResponse<?> practiceReview(HttpServletRequest r,@RequestBody Map<String,Object>b){return ApiResponse.ok(records.review(user(r),b));}
    @GetMapping("/mistakes/review-center") public ApiResponse<?> mistakeReviewCenter(HttpServletRequest r){return ApiResponse.ok(tasks.reviewCenter(user(r)));}
    @PostMapping("/mistakes/review") public ApiResponse<?> recordMistakeReview(HttpServletRequest r,@RequestBody Map<String,Object> b){return ApiResponse.ok(tasks.recordMistakeReview(user(r),b));}
    @PutMapping("/mistakes/{id}") public ApiResponse<?> master(HttpServletRequest r,@PathVariable long id,@RequestBody Map<String,Object>b){tasks.master(user(r),id,yes(b.get("mastered")));return ApiResponse.ok("错题状态已保存",null);}
    @GetMapping("/search") public ApiResponse<?> search(HttpServletRequest r,@RequestParam(defaultValue="")String query,@RequestParam(defaultValue="")String tag){return ApiResponse.ok(search.search(user(r),query,tag));}
    @GetMapping("/graph")
    public ApiResponse<?> graph(HttpServletRequest r, @RequestParam(required=false) Long focus,
                                @RequestParam(defaultValue="5") int limit) {
        return ApiResponse.ok(search.graph(user(r), focus, limit));
    }
    @PostMapping("/assistant") public ApiResponse<?> assistant(HttpServletRequest r,@RequestBody Map<String,Object>b){return ApiResponse.ok(assistant.ask(user(r),b));}
    @GetMapping("/assignments/{id}/export") public ResponseEntity<byte[]> export(HttpServletRequest r,@PathVariable long id){return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=teaching-task-"+id+".zip").body(export.export(user(r),id));}
}
