locals {
  tags = { Project = "CloudDoc", Environment = "prod" }
}

module "networking" {
  source                     = "../../modules/networking"
  aws_region                 = var.aws_region
  name_prefix                = var.name_prefix
  vpc_cidr                   = var.vpc_cidr
  enable_nat_gateway         = var.enable_nat_gateway
  nat_gateway_count          = var.nat_gateway_count
  enable_interface_endpoints = var.enable_interface_endpoints
  tags                       = local.tags
}

module "s3" {
  source                                     = "../../modules/s3"
  name_prefix                                = var.name_prefix
  frontend_bucket_name                       = var.frontend_bucket_name
  documents_bucket_name                      = var.documents_bucket_name
  document_noncurrent_version_retention_days = 90
  tags                                       = local.tags
}

module "alb" {
  source              = "../../modules/alb"
  name_prefix         = var.name_prefix
  vpc_id              = module.networking.vpc_id
  public_subnet_ids   = module.networking.public_subnet_ids
  acm_certificate_arn = var.acm_certificate_arn
  tags                = local.tags
}

resource "aws_security_group" "ecs_tasks" {
  name_prefix = "${var.name_prefix}-ecs-tasks-"
  description = "ECS task inbound from ALB and outbound"
  vpc_id      = module.networking.vpc_id
  ingress {
    from_port       = 8081
    to_port         = 8084
    protocol        = "tcp"
    security_groups = [module.alb.security_group_id]
  }
  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
  tags = merge(local.tags, { Name = "${var.name_prefix}-ecs-tasks-sg" })
}

module "rds" {
  source                = "../../modules/rds"
  name_prefix           = var.name_prefix
  identifier            = "${var.name_prefix}-postgres"
  vpc_id                = module.networking.vpc_id
  database_subnet_ids   = module.networking.database_subnet_ids
  ecs_security_group_id = aws_security_group.ecs_tasks.id
  instance_class        = var.rds_instance_class
  multi_az              = true
  backup_retention_days = var.rds_backup_retention_days
  deletion_protection   = true
  tags                  = local.tags
}

module "messaging" {
  source               = "../../modules/messaging"
  name_prefix          = var.name_prefix
  documents_bucket_id  = module.s3.documents_bucket_id
  documents_bucket_arn = module.s3.documents_bucket_arn
  tags                 = local.tags
}

module "ecs" {
  source                              = "../../modules/ecs"
  name_prefix                         = var.name_prefix
  aws_region                          = var.aws_region
  vpc_id                              = module.networking.vpc_id
  application_subnet_ids              = module.networking.application_subnet_ids
  alb_security_group_id               = module.alb.security_group_id
  alb_dns_name                        = module.alb.dns_name
  ecs_security_group_id               = aws_security_group.ecs_tasks.id
  target_group_arns                   = module.alb.target_group_arns
  log_retention_days                  = 90
  image_tags                          = var.image_tags
  desired_counts                      = { identity = 2, document = 2, processing = 2, enrichment = 2 }
  max_capacity                        = { identity = 6, document = 6, processing = 10 }
  rds_address                         = module.rds.address
  rds_port                            = module.rds.port
  database_name                       = module.rds.database_name
  database_username                   = "clouddoc_admin"
  database_master_secret_arn          = module.rds.master_user_secret_arn
  documents_bucket_id                 = module.s3.documents_bucket_id
  documents_bucket_arn                = module.s3.documents_bucket_arn
  document_processing_queue_url       = module.messaging.document_processing_queue_url
  document_processing_queue_arn       = module.messaging.document_processing_queue_arn
  textract_completion_queue_url       = module.messaging.textract_completion_queue_url
  textract_completion_queue_arn       = module.messaging.textract_completion_queue_arn
  processing_status_queue_url         = module.messaging.processing_status_queue_url
  processing_status_queue_arn         = module.messaging.processing_status_queue_arn
  expense_enrichment_queue_url        = module.messaging.expense_enrichment_queue_url
  expense_enrichment_queue_arn        = module.messaging.expense_enrichment_queue_arn
  expense_enrichment_status_queue_url = module.messaging.expense_enrichment_status_queue_url
  expense_enrichment_status_queue_arn = module.messaging.expense_enrichment_status_queue_arn
  textract_completion_topic_arn       = module.messaging.textract_completion_topic_arn
  textract_notification_role_arn      = module.messaging.textract_notification_role_arn
  bedrock_model_id                    = var.bedrock_model_id
  tags                                = local.tags
}

module "waf" {
  source      = "../../modules/waf"
  name_prefix = var.name_prefix
  tags        = local.tags
  providers   = { aws = aws.us_east_1 }
}

module "cloudfront" {
  source                               = "../../modules/cloudfront"
  name_prefix                          = var.name_prefix
  frontend_bucket_id                   = module.s3.frontend_bucket_id
  frontend_bucket_arn                  = module.s3.frontend_bucket_arn
  frontend_bucket_regional_domain_name = module.s3.frontend_bucket_regional_domain_name
  alb_dns_name                         = module.alb.dns_name
  web_acl_arn                          = module.waf.web_acl_arn
  tags                                 = local.tags
}

module "monitoring" {
  source                         = "../../modules/monitoring"
  name_prefix                    = var.name_prefix
  ecs_cluster_name               = module.ecs.cluster_name
  ecs_service_names              = module.ecs.service_names
  document_processing_queue_name = module.messaging.document_processing_queue_name
  dlq_queue_names = {
    document = module.messaging.document_dlq_name
    textract = module.messaging.textract_dlq_name
  }
  rds_identifier       = "${var.name_prefix}-postgres"
  alb_arn_suffix       = module.alb.arn_suffix
  ecs_cpu_threshold    = 80
  ecs_memory_threshold = 80
  tags                 = local.tags
}
