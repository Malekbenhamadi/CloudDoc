output "frontend_bucket_id" {
  value = aws_s3_bucket.frontend.id
}
output "frontend_bucket_arn" {
  value = aws_s3_bucket.frontend.arn
}
output "documents_bucket_id" {
  value = aws_s3_bucket.documents.id
}
output "documents_bucket_arn" {
  value = aws_s3_bucket.documents.arn
}
output "documents_kms_key_arn" {
  value = aws_kms_key.documents.arn
}
output "frontend_bucket_regional_domain_name" {
  value = aws_s3_bucket.frontend.bucket_regional_domain_name
}
