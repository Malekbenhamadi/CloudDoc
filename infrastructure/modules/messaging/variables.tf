variable "name_prefix" { type = string }
variable "documents_bucket_id" { type = string }
variable "documents_bucket_arn" { type = string }
variable "message_retention_seconds" {
  type    = number
  default = 345600
}
variable "document_visibility_timeout_seconds" {
  type    = number
  default = 300
}
variable "textract_visibility_timeout_seconds" {
  type    = number
  default = 300
}
variable "document_max_receive_count" {
  type    = number
  default = 5
}
variable "textract_max_receive_count" {
  type    = number
  default = 5
}
variable "tags" {
  type    = map(string)
  default = {}
}
