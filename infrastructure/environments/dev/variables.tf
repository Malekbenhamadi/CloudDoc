variable "aws_region" {
  type    = string
  default = "eu-west-1"
}
variable "name_prefix" {
  type    = string
  default = "clouddoc-dev"
}
variable "vpc_cidr" {
  type    = string
  default = "10.20.0.0/16"
}
variable "enable_nat_gateway" {
  type    = bool
  default = false
}
variable "nat_gateway_count" {
  type    = number
  default = 1
}
variable "enable_interface_endpoints" {
  type    = bool
  default = true
}
variable "frontend_bucket_name" { type = string }
variable "documents_bucket_name" { type = string }
variable "acm_certificate_arn" {
  type    = string
  default = null
}
variable "bedrock_model_id" {
  type    = string
  default = "anthropic.claude-3-haiku-20240307-v1:0"
}
variable "rds_instance_class" {
  type    = string
  default = "db.t3.micro"
}
variable "rds_multi_az" {
  type    = bool
  default = false
}
variable "rds_backup_retention_days" {
  type    = number
  default = 1
}
variable "rds_deletion_protection" {
  type    = bool
  default = false
}
variable "image_tags" {
  type    = map(string)
  default = {}
}
variable "desired_counts" {
  type = map(number)
  default = {
    identity   = 1
    document   = 1
    processing = 1
    enrichment = 1
  }
}
