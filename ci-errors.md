# CI build errors
```
49:> Task :app:compileReleaseKotlin FAILED
50:e: file:///home/runner/work/-de-/-de-/app/src/main/java/com/yunduo/stretchbox/ui/screens/DisplayScreen.kt:79:41 Type mismatch: inferred type is Pair<Int, String> but Int was expected
55:* What went wrong:
56:Execution failed for task ':app:compileReleaseKotlin'.
66:org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileReleaseKotlin'.
129:Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
286:Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
320:BUILD FAILED in 35s
```
