variable "name_prefix" { type = string }
variable "frontend_bucket_id" { type = string }
variable "frontend_bucket_arn" { type = string }
variable "frontend_bucket_regional_domain_name" { type = string }
variable "alb_dns_name" { type = string }
variable "web_acl_arn" { type = string }
variable "price_class" {
  type    = string
  default = "PriceClass_100"
}
variable "tags" {
  type    = map(string)
  default = {}
}
