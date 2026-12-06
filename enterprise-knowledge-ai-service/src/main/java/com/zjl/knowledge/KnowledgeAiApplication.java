package com.zjl.knowledge;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * enterprise-knowledge-ai-service 启动入口类
 *
 * 作用：
 * 1. 启动 Spring Boot 应用
 * 2. 扫描业务模块和公共模块中的 Spring Bean
 * 3. 扫描配置属性类
 * 4. 扫描 MyBatis Mapper 接口
 * 5. 开启异步任务支持
 * 6. 开启事务管理支持
 */
@SpringBootApplication(
        scanBasePackages = {
                "com.zjl.knowledge", // 扫描知识库 AI 服务自身的 Controller、Service、Config 等组件
                "com.zjl.common"     // 扫描公共模块中的统一返回、异常处理、工具类、通用配置等组件
        }
)
@ConfigurationPropertiesScan
// 扫描使用 @ConfigurationProperties 标注的配置类，用于将 application.yml 中的配置绑定到 Java 配置对象中

@MapperScan({
        "com.zjl.knowledge.mapper",       // 扫描知识库业务相关的 MyBatis Mapper 接口
        "com.zjl.knowledge.agent.mapper",  // 扫描智能体相关的 MyBatis Mapper 接口
        "com.zjl.knowledge.agent.evaluation"
})
// MyBatis 会为扫描到的 Mapper 接口生成代理对象，
// 这样就可以在 Service 中通过 @Autowired / 构造器注入 Mapper 来操作数据库

@EnableAsync // 开启 Spring 异步任务支持
// 开启后，可以在方法上使用 @Async，让耗时任务放到线程池中异步执行，例如：文档解析、文本切块、向量生成、调用大模型等后台任务

@EnableTransactionManagement
// 开启 Spring 声明式事务管理
// 开启后，可以在 Service 方法上使用 @Transactional
// 用于保证多个数据库操作要么全部成功，要么异常时全部回滚
public class KnowledgeAiApplication {

    /**
     * Spring Boot 应用启动方法
     *
     * @param args 启动参数，例如命令行传入的参数
     */
    public static void main(String[] args) {
        // 启动 Spring Boot 应用，并加载 KnowledgeAiApplication 上的所有配置
        SpringApplication.run(KnowledgeAiApplication.class, args);
    }
}
