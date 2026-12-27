variable "name_prefix" { type = string }
variable "alb_dns_name" {
  type = string
}
variable "aws_region" { type = string }
variable "vpc_id" { type = string }
variable "application_subnet_ids" { type = list(string) }
variable "alb_security_group_id" { type = string }
variable "ecs_security_group_id" { type = string }
variable "target_group_arns" {
  type    = map(string)
  default = {}
}
variable "log_retention_days" {
  type    = number
  default = 30
}
variable "image_tag_mutability" {
  type    = string
  default = "MUTABLE"
}
variable "image_tags" {
  type    = map(string)
  default = {}
}
variable "desired_counts" {
  type    = map(number)
  default = {}
}
variable "service_cpu" {
  type    = map(number)
  default = {}
}
variable "service_memory" {
  type    = map(number)
  default = {}
}
variable "enable_execute_command" {
  type    = bool
  default = false
}
variable "max_capacity" {
  type    = map(number)
  default = {}
}
variable "cpu_target_value" {
  type    = number
  default = 70
}
variable "memory_target_value" {
  type    = number
  default = 80
}
variable "rds_address" { type = string }
variable "rds_port" { type = number }
variable "database_name" { type = string }
variable "database_username" { type = string }
variable "database_master_secret_arn" { type = string }
variable "documents_bucket_id" { type = string }
variable "documents_bucket_arn" { type = string }
variable "document_processing_queue_url" { type = string }
variable "document_processing_queue_arn" { type = string }
variable "textract_completion_queue_url" { type = string }
variable "textract_completion_queue_arn" { type = string }
variable "processing_status_queue_url" { type = string }
variable "processing_status_queue_arn" { type = string }
variable "expense_enrichment_queue_url" { type = string }
variable "expense_enrichment_queue_arn" { type = string }
variable "expense_enrichment_status_queue_url" { type = string }
variable "expense_enrichment_status_queue_arn" { type = string }
variable "textract_completion_topic_arn" { type = string }
variable "textract_notification_role_arn" { type = string }
variable "bedrock_model_id" { type = string }
variable "service_environment" {
  type    = map(map(string))
  default = {}
}
variable "tags" {
  type    = map(string)
  default = {}
}
