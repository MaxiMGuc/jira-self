package com.defectflow.testcase;

import com.defectflow.bug.Bug;
import com.defectflow.bug.repository.BugRepository;
import com.defectflow.project.Project;
import com.defectflow.project.repository.ProjectRepository;
import com.defectflow.security.AccessService;
import com.defectflow.security.CurrentUserService;
import com.defectflow.security.ConflictException;
import com.defectflow.security.ForbiddenException;
import com.defectflow.testcase.repository.TestCaseRepository;
import com.defectflow.testrun.repository.TestResultRepository;
import com.defectflow.testsuite.repository.TestSuiteCaseRepository;
import com.defectflow.user.User;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional
public class TestCaseService {

    private static final Set<String> ALLOWED_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> ALLOWED_STATUSES = Set.of("DRAFT", "READY", "ACTIVE", "ARCHIVED");
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "DRAFT", Set.of("READY"),
            "READY", Set.of("ACTIVE"),
            "ACTIVE", Set.of("ARCHIVED"),
            "ARCHIVED", Set.of()
    );
    private static final String INITIAL_STATUS = "DRAFT";
    private static final long FIRST_TEST_CASE_NUMBER = 1001;

    private final TestCaseRepository testCaseRepository;
    private final ProjectRepository projectRepository;
    private final BugRepository bugRepository;
    private final TestResultRepository testResultRepository;
    private final TestSuiteCaseRepository testSuiteCaseRepository;
    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;
    private final AccessService accessService;

    public TestCaseService(
            TestCaseRepository testCaseRepository,
            ProjectRepository projectRepository,
            BugRepository bugRepository,
            TestResultRepository testResultRepository,
            TestSuiteCaseRepository testSuiteCaseRepository,
            EntityManager entityManager,
            CurrentUserService currentUserService,
            AccessService accessService
    ) {
        this.testCaseRepository = testCaseRepository;
        this.projectRepository = projectRepository;
        this.bugRepository = bugRepository;
        this.testResultRepository = testResultRepository;
        this.testSuiteCaseRepository = testSuiteCaseRepository;
        this.entityManager = entityManager;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    public TestCase create(TestCase testCase, List<TestStepRequest> stepRequests) {
        User actor = currentUserService.requireUser();
        requireCanMutate(actor);
        if (testCase == null) {
            throw new IllegalArgumentException("Test case is required.");
        }

        String code = trimToNull(testCase.getCode());
        if (code == null) {
            code = generateCode();
        } else if (testCaseRepository.existsByCode(code)) {
            throw new IllegalArgumentException("Test case code already exists.");
        }

        testCase.setId(null);
        testCase.setCode(code);
        applyWritableFields(actor, testCase, testCase, true);
        testCase.setStatus(INITIAL_STATUS);
        replaceSteps(testCase, stepRequests);

        return persistAndReload(testCase);
    }

    @Transactional(readOnly = true)
    public List<TestCase> findAll() {
        User actor = currentUserService.requireUser();
        List<Long> projectIds = accessService.visibleProjectIds(actor);
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return testCaseRepository.findByProjectIdInForList(projectIds);
    }

    @Transactional(readOnly = true)
    public Optional<TestCase> findByCode(String code) {
        User actor = currentUserService.requireUser();
        String normalized = trimToNull(code);
        if (normalized == null) {
            throw new IllegalArgumentException("Test case code is required.");
        }
        Optional<TestCase> existing = testCaseRepository.findByCodeWithSteps(normalized);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        accessService.requireViewProject(actor, existing.get().getProject());
        return existing;
    }

    public Optional<TestCase> update(String code, TestCase changes, List<TestStepRequest> stepRequests) {
        User actor = currentUserService.requireUser();
        requireCanMutate(actor);
        if (changes == null) {
            throw new IllegalArgumentException("Test case is required.");
        }

        Optional<TestCase> existing = findByCode(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }

        TestCase testCase = existing.get();
        applyWritableFields(actor, testCase, changes, false);
        testCase.setUpdatedAt(Instant.now());
        replaceSteps(testCase, stepRequests);
        return Optional.of(persistAndReload(testCase));
    }

    public Optional<TestCase> changeStatus(String code, String requestedStatus) {
        User actor = currentUserService.requireUser();
        requireCanMutate(actor);
        Optional<TestCase> existing = findByCode(code);
        if (existing.isEmpty()) {
            return Optional.empty();
        }

        String nextStatus = requireAllowedValue(
                requestedStatus,
                ALLOWED_STATUSES,
                "Test case status must be DRAFT, READY, ACTIVE, or ARCHIVED."
        );

        TestCase testCase = existing.get();
        Set<String> allowedNext = ALLOWED_TRANSITIONS.getOrDefault(testCase.getStatus(), Set.of());
        if (!allowedNext.contains(nextStatus)) {
            throw new IllegalArgumentException(
                    "This status change is not allowed for the current test case state."
            );
        }

        testCase.setStatus(nextStatus);
        testCase.setUpdatedAt(Instant.now());
        return Optional.of(persistAndReload(testCase));
    }

    public boolean delete(String code) {
        User actor = currentUserService.requireUser();
        requireCanMutate(actor);
        Optional<TestCase> existing = findByCode(code);
        if (existing.isEmpty()) {
            return false;
        }
        TestCase testCase = existing.get();
        if (testResultRepository.existsByTestCaseId(testCase.getId())) {
            throw new ConflictException("This test case has execution history and cannot be deleted.");
        }
        if (testSuiteCaseRepository.existsByTestCaseId(testCase.getId())) {
            throw new ConflictException("Remove the test case from its suites before deleting it.");
        }
        testCaseRepository.delete(testCase);
        testCaseRepository.flush();
        return true;
    }

    private void applyWritableFields(User actor, TestCase target, TestCase source, boolean includeAuthor) {
        target.setTitle(requireTitle(source.getTitle()));
        target.setDescription(normalizeOptionalText(source.getDescription(), 2000, "Description"));
        target.setPreconditions(normalizeOptionalText(source.getPreconditions(), 2000, "Preconditions"));
        target.setExpectedResult(requireExpectedResult(source.getExpectedResult()));
        target.setPriority(requireAllowedValue(
                source.getPriority(),
                ALLOWED_PRIORITIES,
                "Test case priority must be LOW, MEDIUM, HIGH, or CRITICAL."
        ));
        target.setProject(requireVisibleProject(actor, source.getProject()));
        if (includeAuthor) {
            target.setAuthor(actor);
        }
        target.setRelatedBug(resolveOptionalRelatedBug(source.getRelatedBug(), target.getProject()));
    }

    private void requireCanMutate(User actor) {
        if (accessService.isDeveloper(actor)) {
            throw new ForbiddenException("Developers can view test cases but cannot change them.");
        }
    }

    private void replaceSteps(TestCase testCase, List<TestStepRequest> stepRequests) {
        testCase.getSteps().clear();
        if (testCase.getId() != null) {
            testCaseRepository.flush();
        }

        List<TestStep> nextSteps = buildSteps(testCase, stepRequests);
        testCase.getSteps().addAll(nextSteps);
    }

    private List<TestStep> buildSteps(TestCase testCase, List<TestStepRequest> stepRequests) {
        List<TestStepRequest> incoming = stepRequests == null ? List.of() : stepRequests;
        List<TestStep> steps = new ArrayList<>();
        Set<Integer> usedNumbers = new HashSet<>();

        for (int index = 0; index < incoming.size(); index++) {
            TestStepRequest request = incoming.get(index);
            if (request == null) {
                throw new IllegalArgumentException("Test step is required.");
            }

            int stepNumber = request.stepNumber() == null ? index + 1 : request.stepNumber();
            if (stepNumber <= 0) {
                throw new IllegalArgumentException("Step number must be greater than 0.");
            }
            if (!usedNumbers.add(stepNumber)) {
                throw new IllegalArgumentException("Step numbers must be unique.");
            }

            TestStep step = new TestStep();
            step.setTestCase(testCase);
            step.setStepNumber(stepNumber);
            step.setAction(requireStepAction(request.action()));
            step.setExpectedResult(normalizeOptionalText(request.expectedResult(), 500, "Step expected result"));
            steps.add(step);
        }

        steps.sort((left, right) -> Integer.compare(left.getStepNumber(), right.getStepNumber()));
        return steps;
    }

    private TestCase persistAndReload(TestCase testCase) {
        TestCase saved = testCaseRepository.save(testCase);
        testCaseRepository.flush();
        entityManager.refresh(saved);
        return testCaseRepository.findByCodeWithSteps(saved.getCode()).orElse(saved);
    }

    private String generateCode() {
        long nextNumber = FIRST_TEST_CASE_NUMBER;
        String code = "TC-" + nextNumber;
        while (testCaseRepository.existsByCode(code)) {
            nextNumber++;
            code = "TC-" + nextNumber;
        }
        return code;
    }

    private Project requireVisibleProject(User actor, Project project) {
        if (project == null || project.getId() == null) {
            throw new IllegalArgumentException("Project is required.");
        }
        Project existing = projectRepository.findById(project.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Project was not found."));
        accessService.requireViewProject(actor, existing);
        return existing;
    }

    private Bug resolveOptionalRelatedBug(Bug relatedBug, Project project) {
        if (relatedBug == null || relatedBug.getId() == null) {
            return null;
        }
        Bug bug = bugRepository.findById(relatedBug.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Related bug was not found."));
        if (!bug.getProject().getId().equals(project.getId())) {
            throw new IllegalArgumentException("Related bug must belong to the same project.");
        }
        return bug;
    }

    private static String requireTitle(String title) {
        String normalized = trimToNull(title);
        if (normalized == null) {
            throw new IllegalArgumentException("Test case title is required.");
        }
        if (normalized.length() > 120) {
            throw new IllegalArgumentException("Test case title must be 120 characters or fewer.");
        }
        return normalized;
    }

    private static String requireExpectedResult(String expectedResult) {
        String normalized = trimToNull(expectedResult);
        if (normalized == null) {
            throw new IllegalArgumentException("Expected result is required.");
        }
        if (normalized.length() > 2000) {
            throw new IllegalArgumentException("Expected result must be 2000 characters or fewer.");
        }
        return normalized;
    }

    private static String requireStepAction(String action) {
        String normalized = trimToNull(action);
        if (normalized == null) {
            throw new IllegalArgumentException("Step action is required.");
        }
        if (normalized.length() > 500) {
            throw new IllegalArgumentException("Step action must be 500 characters or fewer.");
        }
        return normalized;
    }

    private static String requireAllowedValue(String value, Set<String> allowed, String errorMessage) {
        String normalized = trimToNull(value);
        if (normalized == null || !allowed.contains(normalized)) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalized;
    }

    private static String normalizeOptionalText(String value, int maxLength, String fieldName) {
        if (value == null) {
            return "";
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " must be " + maxLength + " characters or fewer.");
        }
        return value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
