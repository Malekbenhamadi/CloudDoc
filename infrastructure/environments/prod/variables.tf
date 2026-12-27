variable "aws_region" {
  type    = string
  default = "eu-west-1"
}
variable "name_prefix" {
  type    = string
  default = "clouddoc-prod"
}
variable "vpc_cidr" {
  type    = string
  default = "10.30.0.0/16"
}
variable "enable_nat_gateway" {
  type    = bool
  default = true
}
variable "nat_gateway_count" {
  type    = number
  default = 2
}
variable "enable_interface_endpoints" {
  type    = bool
  default = true
}
variable "frontend_bucket_name" { type = string }
variable "documents_bucket_name" { type = string }
variable "acm_certificate_arn" { type = string }
variable "bedrock_model_id" { type = string }
variable "rds_instance_class" {
  type    = string
  default = "db.t3.medium"
}
variable "rds_backup_retention_days" {
  type    = number
  default = 30
}
variable "image_tags" {
  type    = map(string)
  default = {}
}
