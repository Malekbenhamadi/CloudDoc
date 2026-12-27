locals {
  common_tags = merge(var.tags, { Module = "ecs" })
  public_services = {
    identity   = { port = 8081 }
    document   = { port = 8082 }
    processing = { port = 8083 }
    enrichment = { port = 8084 }
  }
  all_services = local.public_services
}

resource "aws_ecr_repository" "this" {
  for_each             = local.all_services
  name                 = "${var.name_prefix}/${each.key}-service"
  image_tag_mutability = var.image_tag_mutability

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "KMS"
  }

  tags = merge(local.common_tags, { Service = each.key })
}

resource "aws_ecr_lifecycle_policy" "this" {
  for_each   = aws_ecr_repository.this
  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Expire untagged images after 14 days"
      selection = {
        tagStatus   = "untagged"
        countType   = "imageCountMoreThan"
        countNumber = 14
      }
      action = { type = "expire" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "this" {
  for_each          = local.all_services
  name              = "/ecs/${var.name_prefix}/${each.key}-service"
  retention_in_days = var.log_retention_days
  tags              = merge(local.common_tags, { Service = each.key })
}

resource "aws_ecs_cluster" "this" {
  name = "${var.name_prefix}-cluster"
  setting {
    name  = "containerInsights"
    value = "enabled"
  }
  tags = local.common_tags
}

data "aws_iam_policy_document" "task_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "execution" {
  for_each           = local.all_services
  name               = "${var.name_prefix}-${each.key}-execution"
  assume_role_policy = data.aws_iam_policy_document.task_assume.json
  tags               = merge(local.common_tags, { Service = each.key })
}

resource "aws_iam_role_policy_attachment" "execution" {
  for_each   = aws_iam_role.execution
  role       = each.value.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role" "task" {
  for_each           = local.all_services
  name               = "${var.name_prefix}-${each.key}-task"
  assume_role_policy = data.aws_iam_policy_document.task_assume.json
  tags               = merge(local.common_tags, { Service = each.key })
}

resource "aws_secretsmanager_secret" "identity_jwt" {
  name                    = "${var.name_prefix}/identity/jwt"
  description             = "Identity Service JWT signing keys"
  kms_key_id              = "aws/secretsmanager"
  recovery_window_in_days = 7
  tags                    = merge(local.common_tags, { Service = "identity" })
}

data "aws_iam_policy_document" "task_base" {
  for_each = local.all_services
  statement {
    sid       = "CloudWatchMetrics"
    actions   = ["cloudwatch:PutMetricData"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "task_base" {
  for_each = data.aws_iam_policy_document.task_base
  name     = "cloudwatch-publish"
  role     = aws_iam_role.task[each.key].id
  policy   = each.value.json
}

locals {
  service_environment = {
    for name in keys(local.all_services) : name => merge(
      {
        AWS_REGION                                     = var.aws_region
        DB_URL                                         = "jdbc:postgresql://${var.rds_address}:${var.rds_port}/${var.database_name}?currentSchema=clouddoc_${name}"
        SPRING_FLYWAY_SCHEMAS                          = "clouddoc_${name}"
        SPRING_FLYWAY_DEFAULT_SCHEMA                   = "clouddoc_${name}"
        SPRING_JPA_PROPERTIES_HIBERNATE_DEFAULT_SCHEMA = "clouddoc_${name}"
        S3_BUCKET                                      = var.documents_bucket_id
        DOCUMENT_UPLOADED_QUEUE_URL                    = var.document_processing_queue_url
        TEXTRACT_COMPLETION_QUEUE_URL                  = var.textract_completion_queue_url
        PROCESSING_STATUS_QUEUE_URL                    = var.processing_status_queue_url
        EXPENSE_ENRICHMENT_QUEUE_URL                   = var.expense_enrichment_queue_url
        PROCESSING_ENRICHMENT_STATUS_QUEUE_URL         = var.expense_enrichment_status_queue_url
        TEXTRACT_COMPLETION_TOPIC_ARN                  = var.textract_completion_topic_arn
        TEXTRACT_NOTIFICATION_ROLE_ARN                 = var.textract_notification_role_arn
        BEDROCK_MODEL_ID                               = var.bedrock_model_id
        IDENTITY_JWT_ISSUER                            = "https://identity.${var.name_prefix}.local"
        SECURITY_JWT_ISSUER                            = "https://identity.${var.name_prefix}.local"
        JWT_KEY_ID                                     = "clouddoc-key-1"
        IDENTITY_JWKS_URI                              = "http://${var.alb_dns_name}/.well-known/jwks.json"
      },
      try(var.service_environment[name], {})
    )
  }
}

resource "aws_ecs_task_definition" "this" {
  for_each                 = local.all_services
  family                   = "${var.name_prefix}-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = tostring(try(var.service_cpu[each.key], 512))
  memory                   = tostring(try(var.service_memory[each.key], 1024))
  execution_role_arn       = aws_iam_role.execution[each.key].arn
  task_role_arn            = aws_iam_role.task[each.key].arn

  container_definitions = jsonencode([{
    name      = "${each.key}-service"
    image     = "${aws_ecr_repository.this[each.key].repository_url}:${try(var.image_tags[each.key], "latest")}"
    essential = true
    portMappings = [{
      containerPort = each.value.port
      protocol      = "tcp"
    }]
    environment = [
      for key, value in local.service_environment[each.key] : {
        name  = key
        value = tostring(value)
      }
    ]
    secrets = concat([
      {
        name      = "DB_USERNAME"
        valueFrom = "${var.database_master_secret_arn}:username::"
      },
      {
        name      = "DB_PASSWORD"
        valueFrom = "${var.database_master_secret_arn}:password::"
      }
      ], each.key == "identity" ? [
      {
        name      = "JWT_PRIVATE_KEY_BASE64"
        valueFrom = "${aws_secretsmanager_secret.identity_jwt.arn}:privateKey::"
      },
      {
        name      = "JWT_PUBLIC_KEY_BASE64"
        valueFrom = "${aws_secretsmanager_secret.identity_jwt.arn}:publicKey::"
      }
    ] : [])
    healthCheck = {
      command     = ["CMD-SHELL", "curl --fail --silent http://localhost:${each.value.port}/actuator/health/liveness || exit 1"]
      interval    = 30
      timeout     = 5
      retries     = 3
      startPeriod = 60
    }
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.this[each.key].name
        awslogs-region        = var.aws_region
        awslogs-stream-prefix = "ecs"
      }
    }
  }])

  tags = merge(local.common_tags, { Service = each.key })
}

resource "aws_ecs_service" "this" {
  for_each = local.all_services

  name                   = "${var.name_prefix}-${each.key}"
  cluster                = aws_ecs_cluster.this.id
  task_definition        = aws_ecs_task_definition.this[each.key].arn
  desired_count          = try(var.desired_counts[each.key], 1)
  launch_type            = "FARGATE"
  enable_execute_command = var.enable_execute_command

  network_configuration {
    subnets          = var.application_subnet_ids
    security_groups  = [var.ecs_security_group_id]
    assign_public_ip = false
  }

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  deployment_minimum_healthy_percent = 50
  deployment_maximum_percent         = 200

  dynamic "load_balancer" {
    for_each = contains(keys(local.public_services), each.key) ? [1] : []
    content {
      target_group_arn = var.target_group_arns[each.key]
      container_name   = "${each.key}-service"
      container_port   = each.value.port
    }
  }

  depends_on = [aws_iam_role_policy_attachment.execution]
  tags       = merge(local.common_tags, { Service = each.key })
}

data "aws_iam_policy_document" "execution_secrets" {
  for_each = local.all_services
  statement {
    actions = ["secretsmanager:GetSecretValue"]
    resources = each.key == "identity" ? [
      var.database_master_secret_arn,
      aws_secretsmanager_secret.identity_jwt.arn
    ] : [var.database_master_secret_arn]
  }
}

resource "aws_iam_role_policy" "execution_secrets" {
  for_each = data.aws_iam_policy_document.execution_secrets
  name     = "read-database-secret"
  role     = aws_iam_role.execution[each.key].id
  policy   = each.value.json
}

data "aws_iam_policy_document" "document_access" {
  statement {
    actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"]
    resources = ["${var.documents_bucket_arn}/*"]
  }
  statement {
    actions = [
      "sqs:SendMessage",
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:GetQueueAttributes",
      "sqs:GetQueueUrl"
    ]
    resources = [var.document_processing_queue_arn]
  }
}

resource "aws_iam_role_policy" "document_access" {
  name   = "document-service-access"
  role   = aws_iam_role.task["document"].id
  policy = data.aws_iam_policy_document.document_access.json
}

data "aws_iam_policy_document" "processing_access" {
  statement {
    actions   = ["s3:GetObject"]
    resources = ["${var.documents_bucket_arn}/*"]
  }
  statement {
    actions   = ["textract:StartExpenseAnalysis", "textract:GetExpenseAnalysis"]
    resources = ["*"]
  }
  statement {
    actions   = ["sns:Publish"]
    resources = [var.textract_completion_topic_arn]
  }
  statement {
    actions = [
      "sqs:SendMessage",
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:GetQueueAttributes",
      "sqs:GetQueueUrl"
    ]
    resources = [
      var.document_processing_queue_arn,
      var.textract_completion_queue_arn,
      var.processing_status_queue_arn,
      var.expense_enrichment_queue_arn,
      var.expense_enrichment_status_queue_arn
    ]
  }
}

resource "aws_iam_role_policy" "processing_access" {
  name   = "processing-service-access"
  role   = aws_iam_role.task["processing"].id
  policy = data.aws_iam_policy_document.processing_access.json
}

data "aws_iam_policy_document" "enrichment_access" {
  statement {
    actions   = ["bedrock:InvokeModel"]
    resources = ["arn:aws:bedrock:${var.aws_region}::foundation-model/${var.bedrock_model_id}"]
  }
  statement {
    actions = [
      "sqs:SendMessage",
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:GetQueueAttributes",
      "sqs:GetQueueUrl"
    ]
    resources = [
      var.expense_enrichment_queue_arn,
      var.expense_enrichment_status_queue_arn
    ]
  }
}

resource "aws_iam_role_policy" "enrichment_access" {
  name   = "enrichment-service-access"
  role   = aws_iam_role.task["enrichment"].id
  policy = data.aws_iam_policy_document.enrichment_access.json
}

resource "aws_appautoscaling_target" "this" {
  for_each           = local.public_services
  max_capacity       = try(var.max_capacity[each.key], 4)
  min_capacity       = try(var.desired_counts[each.key], 1)
  resource_id        = "service/${aws_ecs_cluster.this.name}/${aws_ecs_service.this[each.key].name}"
  scalable_dimension = "ecs:service:DesiredCount"
  service_namespace  = "ecs"
}

resource "aws_appautoscaling_policy" "cpu" {
  for_each           = aws_appautoscaling_target.this
  name               = "${var.name_prefix}-${each.key}-cpu"
  policy_type        = "TargetTrackingScaling"
  resource_id        = each.value.resource_id
  scalable_dimension = each.value.scalable_dimension
  service_namespace  = each.value.service_namespace

  target_tracking_scaling_policy_configuration {
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
    target_value       = var.cpu_target_value
    scale_in_cooldown  = 300
    scale_out_cooldown = 60
  }
}

resource "aws_appautoscaling_policy" "memory" {
  for_each           = aws_appautoscaling_target.this
  name               = "${var.name_prefix}-${each.key}-memory"
  policy_type        = "TargetTrackingScaling"
  resource_id        = each.value.resource_id
  scalable_dimension = each.value.scalable_dimension
  service_namespace  = each.value.service_namespace

  target_tracking_scaling_policy_configuration {
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageMemoryUtilization"
    }
    target_value       = var.memory_target_value
    scale_in_cooldown  = 300
    scale_out_cooldown = 60
  }
}

