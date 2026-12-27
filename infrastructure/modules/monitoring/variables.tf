variable "name_prefix" { type = string }
variable "ecs_cluster_name" { type = string }
variable "ecs_service_names" { type = map(string) }
variable "ecs_cpu_threshold" {
  type    = number
  default = 85
}
variable "ecs_memory_threshold" {
  type    = number
  default = 85
}
variable "document_processing_queue_name" { type = string }
variable "queue_backlog_threshold" {
  type    = number
  default = 100
}
variable "dlq_queue_names" { type = map(string) }
variable "rds_identifier" { type = string }
variable "rds_free_storage_threshold_bytes" {
  type    = number
  default = 2147483648
}
variable "alb_arn_suffix" { type = string }
variable "tags" {
  type    = map(string)
  default = {}
}
